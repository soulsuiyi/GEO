package com.geomonitor.brand.repository;

import java.util.Optional;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@Profile("mysql")
public class BrandAccessRepository {
    private final JdbcClient db;

    public BrandAccessRepository(JdbcClient db) {
        this.db = db;
    }

    public Optional<Long> brand(long enterpriseId, long id) {
        return db.sql("SELECT id FROM brand WHERE id=? AND enterprise_id=?")
                .params(id,enterpriseId).query(Long.class).optional();
    }

    public Optional<Long> lockBrand(long enterpriseId, long id) {
        return db.sql("SELECT id FROM brand WHERE id=? AND enterprise_id=? AND status='ACTIVE' FOR UPDATE")
                .params(id,enterpriseId).query(Long.class).optional();
    }

    public Optional<Long> activeMember(long enterpriseId, long userId, String role) {
        return db.sql("""
                SELECT m.user_id FROM enterprise_member m JOIN enterprise e ON e.id=m.enterprise_id
                JOIN sys_user u ON u.id=m.user_id
                WHERE m.enterprise_id=? AND m.user_id=? AND m.status='ACTIVE'
                AND m.role=? AND e.status='ACTIVE' AND u.status='ACTIVE'
                """).params(enterpriseId,userId,role)
                .query(Long.class).optional();
    }

    public String brandName(long enterpriseId, long brandId) {
        return db.sql("SELECT name FROM brand WHERE id=? AND enterprise_id=?")
                .params(brandId,enterpriseId).query(String.class).single();
    }
}
