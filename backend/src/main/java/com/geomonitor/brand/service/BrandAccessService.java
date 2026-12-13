package com.geomonitor.brand.service;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.geomonitor.brand.repository.BrandAccessRepository;
import com.geomonitor.common.enums.EnterpriseRole;
import com.geomonitor.common.enums.EnumCodes;
import com.geomonitor.security.service.AuthService;
import com.geomonitor.security.service.AuthService.Viewer;

@Service
@Profile("mysql")
public class BrandAccessService {
    private final BrandAccessRepository brandRepository;

    public BrandAccessService(BrandAccessRepository brandRepository) {
        this.brandRepository = brandRepository;
    }

    /** 按当前会话的企业查找品牌；品牌不在该企业时统一返回 404。 */
    public void requireBrand(Viewer actor, long id) {
        if (actor.enterpriseId()==null) {
            throw AuthService.forbidden();
        }
        brandRepository.brand(actor.enterpriseId(), id).orElseThrow(BrandAccessService::notFound);
    }

    /** 在调用方事务内锁定启用品牌，并复核成员角色及账号状态。 */
    public void lockWritableBrand(Viewer actor, long id) {
        requireBrand(actor,id);
        brandRepository.lockBrand(actor.enterpriseId(), id).orElseThrow(BrandAccessService::notFound);
        brandRepository.activeMember(actor.enterpriseId(), actor.userId(), actor.role()).orElseThrow(AuthService::forbidden);
    }

    public void requireEditor(Viewer actor) {
        if (!EnumCodes.contains(actor.role(), EnterpriseRole.ENTERPRISE_ADMIN, EnterpriseRole.OPERATOR)) {
            throw AuthService.forbidden();
        }
    }

    public String brandName(Viewer actor, long brandId) {
        return brandRepository.brandName(actor.enterpriseId(), brandId);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
    }
}
