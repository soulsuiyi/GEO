package com.geomonitor.service;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.repository.BrandAccessRepository;
import com.geomonitor.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class BrandAccessService {
    private final BrandAccessRepository brandRepository;

    public BrandAccessService(BrandAccessRepository brandRepository) {
        this.brandRepository = brandRepository;
    }

    void requireBrand(Viewer actor, long id) {
        if (actor.enterpriseId()==null) {
            throw AuthService.forbidden();
        }
        brandRepository.brand(actor.enterpriseId(), id).orElseThrow(BrandAccessService::notFound);
    }

    void lockWritableBrand(Viewer actor, long id) {
        requireBrand(actor,id);
        brandRepository.lockBrand(actor.enterpriseId(), id).orElseThrow(BrandAccessService::notFound);
        brandRepository.activeMember(actor.enterpriseId(), actor.userId(), actor.role()).orElseThrow(AuthService::forbidden);
    }

    void requireEditor(Viewer actor) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.OPERATOR)) {
            throw AuthService.forbidden();
        }
    }

    String brandName(Viewer actor, long brandId) {
        return brandRepository.brandName(actor.enterpriseId(), brandId);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
    }
}
