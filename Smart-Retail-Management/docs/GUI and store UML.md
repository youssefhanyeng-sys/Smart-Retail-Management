# GUI and store layer UML

The screens never call the team's services directly. Each button calls one of three store
classes, which build a `Workspace` over the saved `AppState`, run the services, and save the
result through `StateCoordinator`. The console (`StaffConsole`, `BackOfficeConsole`) calls the
same three classes, so both interfaces follow the same rules.

## Store facade

```mermaid
classDiagram
    class LiveStore {
        +accounts() Accounts
        +backOffice() BackOffice
        +login(String, char[]) StaffSession
        +catalog(StaffSession) Catalog
        +preview(StaffSession, Cart) Order
        +discountNeedsApproval(StaffSession, Cart) boolean
        +checkout(StaffSession, Cart, PaymentMethod, String, char[]) Receipt
        +findCustomers(StaffSession, String) List~CustomerView~
        +registerCustomer(StaffSession, String, String, String, boolean) CustomerView
        +receipts(StaffSession) List~Receipt~
        +alerts(StaffSession) List~Notification~
        +kitchenBoard(StaffSession) List~PreparationTicket~
        +advanceTicket(StaffSession, int, OrderStatus) OrderStatus
        +findSale(StaffSession, int) RefundableSale
        +quoteRefund(StaffSession, int, Map, String) RefundQuote
        +refund(StaffSession, RefundQuote, String, char[], boolean) Return
    }
    class BackOffice {
        +saveShopDetails(StaffSession, ShopDetails) void
        +pointValue(StaffSession) BigDecimal
        +setPointValue(StaffSession, BigDecimal) void
        +addStaff(...) / stock(...) / receiveDelivery(...) / recordWaste(...)
        +suppliers(StaffSession) List~SupplierView~
        +addSupplier(...) / updateSupplier(...) / deactivateSupplier(...)
        +deliveries(StaffSession, String) List~DeliveryView~
        +addDrink(...) / addItem(...) / categories(...)
    }
    class Accounts {
        +report(StaffSession, LocalDate, LocalDate) FinancialReport
        +salesByDay(StaffSession, LocalDate, LocalDate) List~DaySales~
        +recordExpense(...) ExpenseView
        +expenses(StaffSession, LocalDate, LocalDate) List~ExpenseView~
        +currentShift(StaffSession) ShiftView
        +openShift(StaffSession, char[], BigDecimal) ShiftView
        +closeShift(StaffSession, char[], BigDecimal) ShiftView
        +shifts(StaffSession) List~ShiftView~
    }
    class Workspace {
        ~Workspace(AppState, Employee, Clock)
        ~writeBack() void
    }
    class Cart {
        +add(Line) / remove(int) / setQuantity(int, int)
        +setOrderType(OrderType) / setTableNumber(int)
        +setCustomerId(int) / setDiscountPolicyId(int) / setPointsToRedeem(int)
    }
    class StaffSession {
        +getUsername() String
        +getRole() String
        +allows(Permission) boolean
    }
    LiveStore --> Accounts
    LiveStore --> BackOffice
    LiveStore ..> Workspace : builds per command
    BackOffice ..> Workspace
    Accounts ..> Workspace
    LiveStore ..> Cart
    LiveStore ..> StaffSession
    Workspace --> AppState
    LiveStore --> StateCoordinator
```

## Screens

```mermaid
classDiagram
    class MainFrame
    class ScreenController {
        +navigateTo(String) void
        +checkAccess(String) boolean
    }
    class BackOfficeScreen {
        <<abstract>>
        +refresh()*
        #save(String, Change) boolean
    }
    MainFrame --> ScreenController
    MainFrame --> LivePOSScreen : Till
    MainFrame --> KitchenScreen : Kitchen
    MainFrame --> LiveRefundScreen : Receipts
    MainFrame --> LiveShiftScreen : My shift
    MainFrame --> TodayScreen : Today
    LivePOSScreen ..> CheckoutDialog
    LivePOSScreen ..> CustomerDialog
    LivePOSScreen ..> CustomizationDialog
    ReportsScreen ..> SalesChart
    BackOfficeScreen <|-- TodayScreen
    BackOfficeScreen <|-- ReportsScreen
    BackOfficeScreen <|-- SupplierManagementScreen
    BackOfficeScreen <|-- ShiftManagementScreen
    BackOfficeScreen <|-- InventoryManagementScreen
    BackOfficeScreen <|-- ProductManagementScreen
    BackOfficeScreen <|-- EmployeeManagementScreen
    BackOfficeScreen <|-- SettingsScreen
```

## Who sees which screen

| Screen | Owner | Manager | Cashier | Barista |
|---|---|---|---|---|
| Home, Menu, Tables, Staff sign in | Yes | Yes | Yes | Yes |
| Today (landing page) | Yes | Yes | | |
| Till, Receipts, My shift | Yes | Yes | Yes (Till is the landing page) | |
| Kitchen | Yes | Yes | Yes | Yes (landing page) |
| Menu setup, Stock, Suppliers, Staff, Staff shifts, Reports | Yes | Yes | | |
| Shop details | Yes | | | |
