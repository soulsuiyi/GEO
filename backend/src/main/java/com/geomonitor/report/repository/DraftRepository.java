package com.geomonitor.report.repository;

import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.report.entity.ResultAiDraft;

/** 请求领取与写回分开提交，模型推理期间不占用数据库连接或品牌锁。 */
@Repository
@Profile("mysql")
public class DraftRepository {
    private final JdbcClient db;

    public DraftRepository(JdbcClient db) {
        this.db = db;
    }

    public List<ResultAiDraft> completed(long enterprise, long brand, long batch) {
        return db.sql("""
                SELECT d.* FROM result_ai_draft d JOIN monitor_result r ON r.id=d.result_id
                    AND r.enterprise_id=d.enterprise_id AND r.brand_id=d.brand_id
                JOIN monitor_task t ON t.id=r.task_id AND t.enterprise_id=r.enterprise_id AND t.brand_id=r.brand_id
                WHERE d.enterprise_id=? AND d.brand_id=? AND t.batch_id=? AND d.suggestion IS NOT NULL
                """).params(enterprise,brand,batch).query(ResultAiDraft.class).list();
    }

    public boolean reserve(long enterprise, long brand, long result, String request, long user) {
        db.sql("""
                DELETE FROM result_ai_draft WHERE enterprise_id=? AND brand_id=? AND result_id=?
                    AND suggestion IS NULL AND created_at < NOW(6) - INTERVAL 1 MINUTE
                """).params(enterprise,brand,result).update();
        return db.sql("""
                INSERT INTO result_ai_draft(enterprise_id,brand_id,result_id,request_id,created_by)
                SELECT ?,?,?,?,? WHERE NOT EXISTS (SELECT 1 FROM result_ai_draft WHERE result_id=?)
                """).params(enterprise,brand,result,request,user,result).update()==1;
    }

    public boolean complete(long enterprise, long brand, long result, String request, String suggestion) {
        return db.sql("""
                UPDATE result_ai_draft SET suggestion=? WHERE enterprise_id=? AND brand_id=?
                    AND result_id=? AND request_id=? AND suggestion IS NULL
                """).params(suggestion,enterprise,brand,result,request).update()==1;
    }

    public void release(long enterprise, long brand, long result, String request) {
        db.sql("""
                DELETE FROM result_ai_draft WHERE enterprise_id=? AND brand_id=? AND result_id=?
                    AND request_id=? AND suggestion IS NULL
                """).params(enterprise,brand,result,request).update();
    }
}
