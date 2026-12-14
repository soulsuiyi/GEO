package com.geomonitor.report.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.geomonitor.report.entity.AutoReviewTask;
import com.geomonitor.report.entity.BrandAutoReview;

/** 数据库队列只记录归属和状态。原文、知识与密钥在执行时按权限单独读取。 */
@Repository
@Profile("mysql")
public class AutoReviewRepository {
    private final JdbcClient db;

    public AutoReviewRepository(JdbcClient db) { this.db = db; }

    public Optional<BrandAutoReview> authorization(long enterprise,long brand) {
        return db.sql("SELECT * FROM brand_auto_review WHERE enterprise_id=? AND brand_id=?")
                .params(enterprise,brand).query(BrandAutoReview.class).optional();
    }

    public void configure(long enterprise,long brand,long actor,boolean enabled) {
        db.sql("DELETE FROM brand_auto_review WHERE enterprise_id=? AND brand_id=?").params(enterprise,brand).update();
        db.sql("""
                UPDATE auto_review_task SET status='SKIPPED',lease_id=NULL,last_error='AUTHORIZATION_CHANGED',updated_at=NOW(6)
                WHERE enterprise_id=? AND brand_id=? AND status IN ('PENDING','RETRY_WAIT','RUNNING')
                """).params(enterprise,brand).update();
        if (enabled) {
            db.sql("INSERT INTO brand_auto_review(brand_id,enterprise_id,authorized_by,authorized_at) VALUES(?,?,?,NOW(6))")
                    .params(brand,enterprise,actor).update();
        }
    }

    /** 同一事务中以新报告和任务归属交叉校验，失败题没有原文，不会入队。 */
    public void enqueue(long enterprise,long brand,long report) {
        db.sql("""
                INSERT INTO auto_review_task(result_id,enterprise_id,brand_id,report_id,authorized_by,status,
                        attempts,due_at,created_at,updated_at)
                SELECT r.id,r.enterprise_id,r.brand_id,b.id,a.authorized_by,'PENDING',0,NOW(6),NOW(6),NOW(6)
                FROM baseline_report b JOIN brand_auto_review a ON a.enterprise_id=b.enterprise_id AND a.brand_id=b.brand_id
                JOIN monitor_task t ON t.batch_id=b.batch_id AND t.enterprise_id=b.enterprise_id AND t.brand_id=b.brand_id
                JOIN monitor_result r ON r.task_id=t.id AND r.enterprise_id=t.enterprise_id AND r.brand_id=t.brand_id
                WHERE b.enterprise_id=? AND b.brand_id=? AND b.id=? AND t.status='SUCCEEDED' AND r.source_layer='API'
                """).params(enterprise,brand,report).update();
    }

    public Optional<AutoReviewTask> due() {
        return db.sql("""
                SELECT * FROM auto_review_task WHERE status IN ('PENDING','RETRY_WAIT','RUNNING') AND due_at<=NOW(6)
                ORDER BY due_at,result_id LIMIT 1 FOR UPDATE SKIP LOCKED
                """).query(AutoReviewTask.class).optional();
    }

    public AutoReviewTask claim(long result,String lease) {
        db.sql("""
                UPDATE auto_review_task SET status='RUNNING',attempts=attempts+1,lease_id=?,
                    due_at=NOW(6)+INTERVAL 90 SECOND,updated_at=NOW(6) WHERE result_id=?
                """).params(lease,result).update();
        return db.sql("SELECT * FROM auto_review_task WHERE result_id=?").param(result).query(AutoReviewTask.class).single();
    }

    /** 调用前与提交前都验证授权及当前租约，过期或已撤销的执行者不得写回。 */
    public boolean valid(AutoReviewTask job) {
        return db.sql("""
                SELECT 1 FROM auto_review_task t JOIN brand_auto_review a ON a.brand_id=t.brand_id
                    AND a.enterprise_id=t.enterprise_id AND a.authorized_by=t.authorized_by
                WHERE t.result_id=? AND t.enterprise_id=? AND t.brand_id=? AND t.lease_id=?
                    AND t.status='RUNNING' AND t.due_at>NOW(6) FOR UPDATE
                """).params(job.resultId(),job.enterpriseId(),job.brandId(),job.leaseId())
                .query(Integer.class).optional().isPresent();
    }

    public void finish(AutoReviewTask job,String status,String error,int delay) {
        db.sql("""
                UPDATE auto_review_task SET status=?,last_error=?,lease_id=NULL,updated_at=NOW(6),
                    due_at=TIMESTAMPADD(SECOND,?,NOW(6))
                WHERE result_id=? AND lease_id=? AND status='RUNNING'
                """).param(status).param(error).param(delay).param(job.resultId()).param(job.leaseId()).update();
    }

    public List<AutoReviewTask> list(long enterprise,long brand,long report) {
        return db.sql("""
                SELECT * FROM auto_review_task WHERE enterprise_id=? AND brand_id=? AND report_id=? ORDER BY result_id
                """).params(enterprise,brand,report).query(AutoReviewTask.class).list();
    }
}
