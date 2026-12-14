package com.geomonitor;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

/** 手动运行的隔离回归。只接受本机临时库及本地供应商替身，禁止指向开发业务库。 */
public class AsyncBatchSmoke {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private static final String PASSWORD = UUID.randomUUID().toString();
    private static String root;
    private static volatile boolean rejectDeep;
    private static final AtomicInteger autoCalls = new AtomicInteger();
    private static volatile int autoStatus;
    private static volatile boolean holdAuto;
    private static final AtomicInteger pending = new AtomicInteger();

    private static JsonNode call(String verb, String path, String token, Object data, int expected) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(root + path)).header("Content-Type","application/json");
        if (token != null) builder.header("Authorization","Bearer " + token);
        var body = data == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(JSON.writeValueAsBytes(data));
        var response = HTTP.send(builder.method(verb, body).build(), HttpResponse.BodyHandlers.ofString());
        check(response.statusCode() == expected, verb + " " + path + " got " + response.statusCode());
        return JSON.readTree(response.body());
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static String login(String name) throws Exception {
        return call("POST","/auth/login",null,Map.of("loginName",name,"password",PASSWORD),200)
                .get("accessToken").asText();
    }

    public static void main(String[] args) throws Exception {
        String url = System.getenv("GEO_DB_URL");
        if (url == null || !url.matches("jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/geo_async_test[?].*")) {
            throw new IllegalArgumentException("需要本机独立空库 geo_async_test");
        }
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var executor = Executors.newFixedThreadPool(6);
        server.setExecutor(executor);
        var requests = new AtomicInteger();
        var active = new AtomicInteger();
        var peak = new AtomicInteger();
        var analyses = new AtomicInteger();
        server.createContext("/analyze", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                if (rejectDeep) {
                    int call = autoCalls.incrementAndGet();
                    while (holdAuto) {
                        try { Thread.sleep(50); } catch (InterruptedException stop) { return; }
                    }
                    if (call==1 || autoStatus!=0) {
                        exchange.sendResponseHeaders(call==1 ? 503 : autoStatus,-1);
                        return;
                    }
                }
                var hit = Map.of("verdict","VALID","excerpt","local response");
                var draft = Map.of("mentioned",true,"recommended",false,
                        "excerpt",analyses.incrementAndGet()==1 ? "invented" : "Test",
                        "facts",Map.of("1",Map.of("verdict","CORRECT","excerpt","local response")),
                        "citations",rejectDeep ? Map.of() : Map.of("1",hit,"2",hit));
                var body = JSON.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",
                        Map.of("content",JSON.writeValueAsString(draft))))));
                exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.createContext("/", exchange -> {
            boolean deep = exchange.getRequestURI().getPath().equals("/deep");
            if (deep) peak.accumulateAndGet(active.incrementAndGet(), Math::max);
            pending.incrementAndGet();
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                int n = requests.incrementAndGet();
                try { Thread.sleep(rejectDeep ? 300 : 70); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
                var body = JSON.writeValueAsBytes(Map.of("choices",List.of(Map.of("message",Map.of("content","不推荐 Test。local response")))));
                exchange.sendResponseHeaders(n == 1 || (rejectDeep && deep) ? 503 : 200, body.length);
                exchange.getResponseBody().write(body);
            } finally {
                pending.decrementAndGet();
                if (deep) active.decrementAndGet();
            }
        });
        server.start();
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort();
        try (var ctx = SpringApplication.run(GeomonitorApplication.class, "--server.port=0","--server.address=127.0.0.1",
                "--spring.profiles.active=mysql","--spring.datasource.url=" + url,
                "--GEO_BOOTSTRAP_ADMIN_LOGIN=fixture","--GEO_BOOTSTRAP_ADMIN_PASSWORD=" + PASSWORD,
                "--GEO_REAL_API_ENABLED=true","--GEO_SIMULATION_ENABLED=false","--geo.api.dispatch-ms=40",
                "--GEO_API_PLATFORM_CONCURRENCY=2","--GEO_API_DEEPSEEK_CONCURRENCY=2","--GEO_API_PLATFORM_INTERVAL_MS=20","--GEO_API_RETRIES=1",
                "--geo.redis-streams.key=geo:test:" + UUID.randomUUID(),
                "--GEO_CHANNEL_KEY_MASTER="+java.util.Base64.getEncoder().encodeToString(new byte[32]),
                "--GEO_REVIEW_BRAND_1_1=Test","--GEO_REVIEW_ENABLED=true","--GEO_REVIEW_MODEL=fixture","--GEO_REVIEW_API_KEY=fixture",
                "--GEO_REVIEW_API_ENDPOINT="+endpoint+"/analyze",
                "--DEEPSEEK_API_ENDPOINT=" + endpoint + "/deep","--DASHSCOPE_API_ENDPOINT=" + endpoint + "/qwen",
                "--DEEPSEEK_API_KEY=fixture","--DASHSCOPE_API_KEY=fixture")) {
            root = "http://127.0.0.1:" + ((ServletWebServerApplicationContext)ctx).getWebServer().getPort() + "/api/v1";
            boolean streams = ctx.getEnvironment().getProperty("geo.redis-streams.enabled", Boolean.class, false);
            check(streams == !ctx.getBeansOfType(com.geomonitor.scheduler.MonitoringPlanStream.class).isEmpty(), "stream mode");
            System.out.println("STREAMS=" + streams);
            verify(ctx.getBean(JdbcClient.class));
            check(peak.get() == 1, "platform concurrency");
            System.out.println("ASYNC_OK requests=" + requests.get() + " peak=" + peak.get());
        } finally {
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private static void verify(JdbcClient db) throws Exception {
        String admin = login("fixture");
        for (String name : List.of("orgone","orgtwo")) {
            call("POST","/platform/enterprises",admin,Map.of("name",name,"code",name,"loginName",name,"password",PASSWORD),201);
        }
        String token = login("orgone");
        String outside = login("orgtwo");
        long brand = call("POST","/brands",token,Map.of("name","Placeholder","code","one"),201).get("id").asLong();
        long other = call("POST","/brands",token,Map.of("name","Other","code","two"),201).get("id").asLong();
        String base = "/brands/" + brand + "/monitoring";
        String jobs = base + "/api-batches";
        db.sql("""
                INSERT INTO question(enterprise_id,brand_id,category,user_perspective,intent_type,question_text,
                    source_type,status,confirmed_by,confirmed_at,created_by,priority)
                SELECT b.enterprise_id,b.id,'BRAND','USER','LEARN',CONCAT('fixture ',x.n,'-',y.n),
                    'MANUAL','ACTIVE',u.id,NOW(6),u.id,'CORE'
                FROM brand b JOIN sys_user u ON u.login_name='orgone'
                CROSS JOIN JSON_TABLE('[0,1,2,3,4,5,6,7,8,9]', '$[*]' COLUMNS(n INT PATH '$')) x
                CROSS JOIN JSON_TABLE('[0,1,2,3,4,5,6,7,8,9]', '$[*]' COLUMNS(n INT PATH '$')) y WHERE b.id=?
                """).param(brand).update();
        String knowledge = "/brands/"+brand+"/knowledge";
        long fact = call("POST",knowledge,token,Map.of("factContent","Fixture fact",
                "evidenceUrl","https://example.org/fact"),201).get("id").asLong();
        String revisions = knowledge+"/"+fact+"/revisions";
        long revision = call("GET",revisions,token,null,200).get(0).get("id").asLong();
        call("POST",revisions+"/"+revision+"/submit",token,null,204);
        call("POST",revisions+"/"+revision+"/review",token,Map.of("decision","APPROVED","reason","fixture"),204);
        db.sql("INSERT INTO question_fact SELECT enterprise_id,brand_id,id,? FROM question WHERE brand_id=? ORDER BY id LIMIT 2")
                .params(fact,brand).update();
        var ids = db.sql("SELECT id FROM platform WHERE code IN ('DEEPSEEK','QWEN')").query(Long.class).list();
        String platforms = "/platform/collection/platforms";
        var channel = db.sql("SELECT platform_id,id FROM platform_channel WHERE adapter_code='DEEPSEEK_API'")
                .query().singleRow();
        String path = platforms + "/" + channel.get("platform_id") + "/channels/" + channel.get("id");
        String modelPath = "/platform/collection/review-model";
        var model = new java.util.HashMap<String,Object>();
        model.put("platformId",channel.get("platform_id"));
        model.put("channelId",channel.get("id"));
        model.put("modelName","fixture-model");
        model.put("enabled",true);
        model.put("timeoutMs",15000);
        model.put("useChannelKey",true);
        call("GET",modelPath,token,null,403);
        call("PUT",modelPath,token,model,403);
        call("PUT",modelPath,admin,model,409);
        model.put("useChannelKey",false);
        model.put("key","isolated-secret");
        model.put("timeoutMs",15001);
        call("PUT",modelPath,admin,model,400);
        model.put("timeoutMs",12000);
        call("PUT",modelPath,admin,model,204);
        model.remove("key");
        call("PUT",modelPath,admin,model,204);
        var state = call("GET",modelPath,admin,null,200);
        check(state.path("ready").asBoolean() && !state.toString().contains("isolated-secret")
                && state.get("timeoutMs").asInt()==12000 && state.path("hasKey").asBoolean(),"independent key");
        call("POST",modelPath+"/disable",admin,null,204);
        check(!call("GET",modelPath,admin,null,200).path("ready").asBoolean(),"no fallback after disabling");
        call("PUT",path+"/api-key",admin,Map.of("key","fixture"),204);
        model.put("useChannelKey",true);
        call("PUT",modelPath,admin,model,204);
        check(call("GET",modelPath,admin,null,200).path("ready").asBoolean(),"shared key");
        call("DELETE",path+"/api-key",admin,null,204);
        check(!call("GET",modelPath,admin,null,200).path("ready").asBoolean(),"revoked channel");
        call("PUT",path+"/api-key",admin,Map.of("key","fixture"),204);
        call("DELETE",modelPath,admin,null,204);
        check(!call("GET",modelPath,admin,null,200).path("configured").asBoolean(),"reset");
        System.out.println("MODEL_CONFIG_OK");
        var settings = new java.util.HashMap<String,Integer>(Map.of("apiTimeoutMs",15000,"apiConcurrency",1,
                "apiIntervalMs",0,"apiRetries",1));
        var config = Map.of("code","API","adapterCode","DEEPSEEK_API","enabled",true,"displayOrder",10,"apiSettings",settings);
        call("PUT",path,token,config,403);
        settings.put("apiRetries",4);
        call("PUT",path,admin,config,400);
        settings.put("apiRetries",1);
        call("PUT",path,admin,config,204);
        check(call("GET",platforms,admin,null,200).findValues("apiSettings").contains(JSON.valueToTree(settings)), "limits");
        settings.clear();
        call("PUT",path,admin,config,204);
        check(db.sql("SELECT api_concurrency IS NULL FROM platform_channel WHERE adapter_code='DEEPSEEK_API'")
                .query(Boolean.class).single(), "inherit");
        settings.putAll(Map.of("apiTimeoutMs",15000,"apiConcurrency",1,"apiIntervalMs",0,"apiRetries",1));
        call("PUT",path,admin,config,204);
        var input = Map.of("questionLimit",100,"platformIds",ids);
        long id = call("POST",base+"/diagnoses",token,input,201).get("batchId").asLong();
        check(id > 0,"batch id");
        check(id == call("POST",base+"/diagnoses",token,input,201).get("batchId").asLong(), "dedup");
        String control = jobs + "/" + id + "/";
        call("POST",control+"PAUSE",outside,null,404);
        call("GET",jobs,outside,null,404);
        call("GET","/brands/"+other+"/monitoring/api-batches?batchId="+id,token,null,404);
        call("POST",control+"PAUSE",token,null,204);
        Thread.sleep(400);
        var paused = call("GET",jobs,token,null,200).get(0);
        check(paused.get("total").asInt()==200 && paused.get("status").asText().equals("PAUSED"),"pause");
        // 模拟一个已领取但进程中断的任务，确认重领时关闭旧尝试。
        long stale = db.sql("SELECT MAX(id) FROM monitor_task WHERE status='PENDING' AND batch_id=?")
                .param(id).query(Long.class).single();
        db.sql("UPDATE monitor_task SET status='RUNNING',lease_expires_at=NOW(6)-INTERVAL 1 SECOND WHERE id=?").param(stale).update();
        db.sql("INSERT INTO monitor_attempt(task_id,attempt_no,status,started_at) VALUES (?,1,'RUNNING',NOW(6))").param(stale).update();
        call("POST",control+"RESUME",token,null,204);
        JsonNode done = null;
        for (int i=0; i<240; i++) {
            Thread.sleep(250);
            done = call("GET",jobs+"?batchId="+id,token,null,200).get(0);
            if (done.path("reportId").asLong()>0) break;
        }
        check(done != null && done.path("succeeded").asInt()==200,"completion " + done);
        check(db.sql("SELECT COUNT(*) FROM monitor_attempt WHERE status='EXPIRED'").query(Integer.class).single()==1,"expiry");
        check(db.sql("SELECT COUNT(*) FROM monitor_attempt WHERE error_code='API_HTTP_503' AND duration_ms>0")
                .query(Integer.class).single()==1,"retry");
        long report = done.get("reportId").asLong();
        var detail = call("GET",base+"/reports/"+report,token,null,200);
        check(JSON.readTree(detail.get("metricsSnapshot").asText()).size()==2,"platform aggregation");
        verifyReview(db,base,report,revision,token,outside,other);
        String toggle = base+"/auto-review";
        check(!call("GET",toggle,token,null,200).get("enabled").asBoolean(),"default off");
        check(db.sql("SELECT COUNT(*) FROM auto_review_task").query(Integer.class).single()==0,"no historical jobs");
        call("PUT",toggle,login("reviewtester"),Map.of("enabled",true),403);
        call("PUT",toggle,outside,Map.of("enabled",true),404);
        call("PUT",toggle,token,Map.of("enabled",true),204);
        check(!call("GET","/brands/"+other+"/monitoring/auto-review",token,null,200).get("enabled").asBoolean(),"brand isolation");
        rejectDeep = true;
        long partial = call("POST",base+"/diagnoses",token,Map.of("questionLimit",1,"platformIds",ids),201)
                .get("batchId").asLong();
        for (int i=0; i<80; i++) {
            Thread.sleep(150);
            done = call("GET",jobs+"?batchId="+partial,token,null,200).get(0);
            if (done.path("reportId").asLong()>0) break;
        }
        check("PARTIAL".equals(done.path("status").asText()), "expected partial " + done);
        var partialMetrics = call("GET",base+"/reports/"+done.get("reportId").asLong()+"/analysis",token,null,200);
        check(partialMetrics.get("platforms").size()==2 && partialMetrics.findValues("failed").stream()
                .anyMatch(v -> v.asInt()==1), "failed platform retained");
        var failure = call("GET",base+"/reports/"+done.get("reportId").asLong()+"/failures",token,null,200).get(0);
        check(failure.get("retryCount").asInt()==1 && failure.get("attempts").size()==2
                && failure.get("attempts").get(1).get("durationMs").asInt()>0
                && failure.get("question").asText().startsWith("fixture"), "failure details");
        String taskPath = base+"/reports/"+done.get("reportId").asLong()+"/auto-reviews";
        call("GET",taskPath,outside,null,404);
        var success = awaitAuto(taskPath,token,"SUCCEEDED");
        check(success.get("retryCount").asInt()==1 && autoCalls.get()==2,"automatic retry");
        check(db.sql("SELECT COUNT(*) FROM auto_review_task").query(Integer.class).single()==1,"failed answers excluded");
        check(call("GET",base+"/reports/"+done.get("reportId").asLong()+"/analysis",token,null,200)
                .get("reviews").get(0).path("suggestion").path("model").asText().equals("fixture"),"model draft");
        autoStatus = 401;
        String unauthorized = singleRun(base,token,ids);
        check(awaitAuto(unauthorized,token,"FAILED").get("attempts").asInt()==1,"permanent error");
        autoStatus = 0;
        // 模拟领取任务后进程退出，租约过期后应能继续处理同一回答。
        check(db.sql("""
                UPDATE auto_review_task SET status='RUNNING', lease_id='expired-test', due_at=NOW(6)-INTERVAL 1 SECOND
                WHERE status='FAILED' AND attempts=1
                """).update()==1,"simulate expired auto lease");
        check(awaitAuto(unauthorized,token,"SUCCEEDED").get("attempts").asInt()==2,"expired auto lease");
        autoStatus = 503;
        String exhausted = singleRun(base,token,ids);
        check(awaitAuto(exhausted,token,"FAILED").get("attempts").asInt()==3,"retry budget");
        autoStatus = 0;
        holdAuto = true;
        try {
            String stopped = singleRun(base,token,ids);
            var active = awaitAuto(stopped,token,"RUNNING");
            call("PUT",toggle,token,Map.of("enabled",false),204);
            holdAuto = false;
            awaitAuto(stopped,token,"SKIPPED");
            Thread.sleep(400);
            check(db.sql("SELECT COUNT(*) FROM result_ai_draft WHERE result_id=? AND suggestion IS NOT NULL")
                    .param(active.get("resultId").asLong()).query(Integer.class).single()==0,"late AI blocked");
        } finally { holdAuto = false; }
        System.out.println("AUTO_REVIEW_OK");
        long plan = call("POST",base+"/plans",token,Map.of("sourceReportId",report,"intervalDays",1,"name","test"),201)
                .get("id").asLong();
        String run = base+"/plans/"+plan+"/runs";
        long batch = call("POST",run,token,null,201).get("batchId").asLong();
        call("POST",run,token,null,409);
        for (int i=0; i<100 && pending.get()==0; i++) Thread.sleep(25);
        check(pending.get()>0, "expected in-flight request");
        call("POST",jobs+"/"+batch+"/CANCEL",token,null,204);
        Thread.sleep(600);
        check(db.sql("SELECT COUNT(*) FROM monitor_result r JOIN monitor_task t ON r.task_id=t.id WHERE t.batch_id=?")
                .param(batch).query(Integer.class).single()==0,"late write");

        var cancelled = call("GET",jobs+"?monitoring=true",token,null,200).get(0);
        check(cancelled.path("status").asText().equals("CANCELLED") && cancelled.path("reportId").asLong()==0,"cancel");
    }

    private static String singleRun(String base,String token,List<Long> ids) throws Exception {
        long id=call("POST",base+"/diagnoses",token,Map.of("questionLimit",1,"platformIds",ids),201).get("batchId").asLong();
        for (int i=0;i<120;i++) {
            Thread.sleep(150);
            long report=call("GET",base+"/api-batches?batchId="+id,token,null,200).get(0).path("reportId").asLong();
            if (report>0) return base+"/reports/"+report+"/auto-reviews";
        }
        throw new AssertionError("missing report");
    }

    private static JsonNode awaitAuto(String path,String token,String status) throws Exception {
        JsonNode tasks=null;
        for (int i=0;i<100;i++) {
            tasks=call("GET",path,token,null,200);
            if (tasks.size()==1 && status.equals(tasks.get(0).path("status").asText())) return tasks.get(0);
            Thread.sleep(150);
        }
        throw new AssertionError("expected "+status+" got "+tasks);
    }

    private static void verifyReview(JdbcClient db,String base,long report,long revision,String token,
                                     String outside,long other) throws Exception {
        String path = base+"/reports/"+report;
        long result = db.sql("""
                SELECT r.id FROM monitor_result r JOIN monitor_task t ON t.id=r.task_id
                JOIN platform_channel c ON c.id=t.channel_id WHERE c.adapter_code='DEEPSEEK_API'
                ORDER BY t.question_id LIMIT 1
                """).query(Long.class).single();
        db.sql("""
                INSERT INTO monitor_citation(result_id,sequence_no,source_url,cited_snippet,origin)
                VALUES (?,1,'https://example.org','test','MODEL_TEXT'),(?,2,'https://example.org/b','test','API_STRUCTURED')
                """).params(result,result).update();
        String endpoint = path+"/results/"+result+"/review";
        var request = Map.of("mentioned",true,"recommended",true,"facts",Map.of(revision,"CORRECT"),
                "citations",Map.of(1,"VALID",2,"PENDING"));
        call("GET",path+"/analysis",outside,null,404);
        call("PUT","/brands/"+other+"/monitoring/reports/"+report+"/results/"+result+"/review",token,request,404);
        call("PUT",endpoint,token,Map.of("mentioned",true,"recommended",false,"facts",Map.of(),
                "citations",Map.of(1,"VALID",2,"PENDING")),400);
        call("POST","/members",token,Map.of("loginName","reviewtester","password",PASSWORD,"role","REVIEWER"),201);
        call("POST","/members",token,Map.of("loginName","viewtester","password",PASSWORD,"role","VIEWER"),201);
        String ai = path+"/results/"+result+"/suggestion";
        var local = call("GET",path+"/analysis",token,null,200);
        check(local.get("preliminary").get(0).get("recommended").asInt()==0
                && local.get("preliminary").get(0).get("mentioned").asInt()==100,"negative mention");
        call("POST",ai,login("viewtester"),null,403);
        call("POST",ai,outside,null,404);
        call("POST",ai,token,null,502);
        call("POST",ai,token,null,204);
        call("POST",ai,token,null,409);
        var draft = call("GET",path+"/analysis",token,null,200);
        check(draft.get("preliminary").findValues("valid").stream().mapToInt(JsonNode::asInt).sum()==2,"AI preview");
        check(draft.get("platforms").findValues("valid").stream().mapToInt(JsonNode::asInt).sum()==0,"isolated");
        call("PUT",endpoint,login("viewtester"),request,403);
        call("PUT",endpoint,login("reviewtester"),request,204);
        call("PUT",endpoint,token,request,409);
        var response = call("GET",path+"/analysis",token,null,200);
        var metrics = response.get("platforms");
        var row = metrics.get(0).path("citations").asInt()==2 ? metrics.get(0):metrics.get(1);
        check(row.get("questions").asInt()==100 && row.get("mentionRate").asDouble()==1
                && row.get("accuracy").asDouble()==50 && row.get("validity").asDouble()==50
                && row.get("pending").asInt()==99 && row.get("pendingFacts").asInt()==1
                && row.get("pendingCitations").asInt()==1 && row.get("score").asInt()==35,"metrics "+row);
        check(metrics.get(0).get("score").isNull() || metrics.get(1).get("score").isNull(),"missing citations");
        check(call("GET",path+"/results",token,null,200).toString().contains("VALID"),"citation status");
        var trends = call("GET",base+"/trends",token,null,200);
        check(trends.size()==2 && trends.findValues("mentioned").stream().mapToInt(JsonNode::asInt).sum()==1,
                "API trends");
        var review = java.util.stream.StreamSupport.stream(response.get("reviews").spliterator(),false)
                .filter(v -> v.get("resultId").asLong()==result).findFirst().orElseThrow();
        call("PUT",endpoint,token,Map.of("mentioned",true,"recommended",false,"facts",Map.of(revision,"INCORRECT"),
                "citations",Map.of(1,"INVALID",2,"VALID"),"previousReview",review.get("reviewedAt")),204);
        check(db.sql("SELECT COUNT(*) FROM operation_audit WHERE object_type='MONITOR_RESULT' AND object_id=?")
                .param(result).query(Integer.class).single()==2,"review audit");
        call("POST",ai,token,null,409);
        var updated = call("GET",path+"/analysis",token,null,200);
        check(updated.get("preliminary").findValues("valid").stream().mapToInt(JsonNode::asInt).sum()==1,"manual wins");
        System.out.println("REVIEW_OK AI_OK");
    }
}
