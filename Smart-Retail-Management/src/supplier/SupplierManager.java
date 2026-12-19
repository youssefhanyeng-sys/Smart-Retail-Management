package supplier;

import authentication_and_security.Employee;
import authentication_and_security.Permission;

import util.IdGenerator;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiPredicate;

/** Supplier master records for one in-memory state. The caller supplies the permission check. */
public final class SupplierManager {
    private final Map<String, Supplier> suppliers = new LinkedHashMap<>();
    private final BiPredicate<Employee, Permission> allowed;

    public SupplierManager(BiPredicate<Employee, Permission> allowed) {
        this.allowed = Objects.requireNonNull(allowed);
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
        if (suppliers.containsKey(supplier.getSupplierId())) {
            throw new IllegalArgumentException("Duplicate supplier ID: " + supplier.getSupplierId());
        }
        requireUniqueName(supplier);
        suppliers.put(supplier.getSupplierId(), supplier);
    }

    public synchronized void updateSupplier(Employee actor, Supplier supplier) {
        require(actor);
        Objects.requireNonNull(supplier, "Supplier is required");
        if (!suppliers.containsKey(supplier.getSupplierId())) {
            throw new IllegalArgumentException("Unknown supplier: " + supplier.getSupplierId());
        }
        requireUniqueName(supplier);
        suppliers.put(supplier.getSupplierId(), supplier);
    }

    /** Deactivates only: past purchases keep pointing at the supplier. */
    public synchronized void removeSupplier(Employee actor, String id) {
        require(actor);
        findSupplier(id).deactivate();
    }

    public synchronized Supplier findSupplier(String id) {
        Supplier supplier = suppliers.get(id);
        if (supplier == null) {
            throw new IllegalArgumentException("Unknown supplier: " + id);
        }
        return supplier;
    }

    /** Active and inactive suppliers, in insertion order. */
    public synchronized List<Supplier> getSuppliers() {
        return List.copyOf(suppliers.values());
    }

    private void requireUniqueName(Supplier supplier) {
        for (Supplier current : suppliers.values()) {
            if (!current.getSupplierId().equals(supplier.getSupplierId())
                    && current.getCompanyName().equalsIgnoreCase(supplier.getCompanyName())) {
                throw new IllegalArgumentException("Duplicate supplier name");
            }
        }
    }
}
