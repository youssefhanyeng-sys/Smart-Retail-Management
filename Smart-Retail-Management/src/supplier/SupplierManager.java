package supplier;

import persistence.AppState;

import authentication_and_security.Employee;
import authentication_and_security.Permission;

import util.IdGenerator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;

/**
 * Supplier records. They live in the shop's AppState, so a command's changes are saved
 * with everything else; the caller supplies the permission check.
 */
public final class SupplierManager {
    private final AppState state;
    private final BiPredicate<Employee, Permission> allowed;

    public SupplierManager(AppState state, BiPredicate<Employee, Permission> allowed) {
        this.state = Objects.requireNonNull(state);
        this.allowed = Objects.requireNonNull(allowed);
    }

    /** A manager over its own empty state, for unit tests and standalone use. */
    public SupplierManager(BiPredicate<Employee, Permission> allowed) {
        this(new AppState(), allowed);
    }

    private void require(Employee actor) {
        if (actor == null || !allowed.test(actor, Permission.MANAGE_SUPPLIERS)) {
            throw new SecurityException("Missing permission: " + Permission.MANAGE_SUPPLIERS);
        }
    }

    public synchronized Supplier createSupplier(
            Employee actor, IdGenerator ids, String companyName, String contactPerson,
            String phone, String email, String address, String notes) {
        require(actor);
        String id = Integer.toString(ids.nextId(IdGenerator.Category.SUPPLIER));
        Supplier supplier = new Supplier(id, companyName, contactPerson, phone, email, address, notes);
        addSupplier(actor, supplier);
        return supplier;
    }

    public synchronized void addSupplier(Employee actor, Supplier supplier) {
        require(actor);
        Objects.requireNonNull(supplier, "Supplier is required");
        if (find(supplier.getSupplierId()) != null) {
            throw new IllegalArgumentException("Duplicate supplier ID: " + supplier.getSupplierId());
        }
        requireUniqueName(supplier.getSupplierId(), supplier.getCompanyName());
        state.addSupplier(supplier);
    }

    /** Copies the given details onto the saved supplier with the same ID. */
    public synchronized void updateSupplier(Employee actor, Supplier supplier) {
        require(actor);
        Objects.requireNonNull(supplier, "Supplier is required");
        Supplier saved = findSupplier(supplier.getSupplierId());
        requireUniqueName(supplier.getSupplierId(), supplier.getCompanyName());
        saved.updateContactDetails(supplier.getCompanyName(), supplier.getContactPerson(),
                supplier.getPhone(), supplier.getEmail(), supplier.getAddress());
        saved.setNotes(supplier.getNotes());
        if (!supplier.isActive()) saved.deactivate();
    }

    /** Deactivates only: past purchases keep pointing at the supplier. */
    public synchronized void removeSupplier(Employee actor, String id) {
        require(actor);
        findSupplier(id).deactivate();
    }

    public synchronized Supplier findSupplier(String id) {
        Supplier supplier = find(id);
        if (supplier == null) {
            throw new IllegalArgumentException("Unknown supplier: " + id);
        }
        return supplier;
    }

    /** Active and inactive suppliers, in the order they were added. */
    public synchronized List<Supplier> getSuppliers() {
        return List.copyOf(state.getSuppliers());
    }

    private Supplier find(String id) {
        for (Supplier supplier : state.getSuppliers()) {
            if (supplier.getSupplierId().equals(id)) return supplier;
        }
        return null;
    }

    private void requireUniqueName(String id, String companyName) {
        for (Supplier current : state.getSuppliers()) {
            if (!current.getSupplierId().equals(id)
                    && current.getCompanyName().equalsIgnoreCase(companyName.strip())) {
                throw new IllegalArgumentException("Duplicate supplier name");
            }
        }
    }
}
