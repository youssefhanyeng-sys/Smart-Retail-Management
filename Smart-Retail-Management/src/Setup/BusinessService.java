package Setup;

import Shifts.AuditLog.Action;
import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.Owner;
import authentication_and_security.Permission;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import persistence.AppState;

public final class BusinessService {
    private final AppState state;
    private final AuthenticationService auth;

    public BusinessService(AppState state, AuthenticationService auth) {
        if (state == null || auth == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.state = state;
        this.auth = auth;
    }

    public CoffeeShop configureBusiness(CoffeeShop shop, Owner owner) {
        synchronized (state) {
            CoffeeShop existing = state.getCoffeeShop();
            if ((existing != null && existing.getBusinessId() != null) || !state.getEmployees().isEmpty()) {
                throw new BusinessException(BusinessCode.SETUP_COMPLETE);
            }
            if (shop == null || shop.getBusinessId() == null || owner == null || !owner.isActive()) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            state.setCoffeeShop(shop);
            state.addEmployee(owner);
            state.log(owner, Action.SETUP, shop.getBusinessId());
            return state.getCoffeeShop();
        }
    }

    public void updateBusiness(Employee actor, CoffeeShop shop) {
        synchronized (state) {
            Employee account = auth.authorize(state, actor, Permission.MANAGE_BUSINESS);
            CoffeeShop current = state.getCoffeeShop();
            if (shop == null || shop.getBusinessId() == null || current == null || !shop.getBusinessId().equals(current.getBusinessId())) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            CoffeeShop updated = shop.copy();
            updated.replace(current.getSettings());
            state.setCoffeeShop(updated);
            state.log(account, Action.DETAILS, updated.getBusinessId());
        }
    }

    public void updateSettings(Employee actor, StoreSettings settings) {
        synchronized (state) {
            Employee account = auth.authorize(state, actor, Permission.MANAGE_BUSINESS);
            CoffeeShop shop = state.getCoffeeShop();
            if (shop == null || shop.getBusinessId() == null) {
                throw new BusinessException(BusinessCode.NOT_FOUND);
            }
            shop.replace(settings);
            state.setCoffeeShop(shop);
            state.log(account, Action.SETTINGS, shop.getBusinessId());
        }
    }
}
