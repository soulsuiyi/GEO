package com.geomonitor.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import com.geomonitor.tenant.service.TenantService;

@Configuration
@Profile("mysql")
public class PlatformBootstrap {
    @Bean
    ApplicationRunner initializePlatformAdmin(TenantService tenants,
            @Value("${GEO_BOOTSTRAP_ADMIN_LOGIN:}") String login,
            @Value("${GEO_BOOTSTRAP_ADMIN_PASSWORD:}") String password) {
        return args -> tenants.bootstrap(login, password);
    }
}
