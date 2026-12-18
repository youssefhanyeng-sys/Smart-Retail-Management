# Business module UML

Each diagram lists members declared by that class. The shared AppState diagram shows the business-facing members. The four roles inherit the common employee members shown in the `Employee` diagram.

- `+` public, `#` protected, `~` package access, `-` private.
- A trailing `$` marks a static member and a trailing `*` marks an abstract method. Java supplies the enum constructors, `values` and `valueOf`.

## Employee

```mermaid
classDiagram
    class Employee {
        <<abstract>>
        -String employeeId
        -String username
        -LocalDate hireDate
        -Password password
        -String fullName
        -String phone
        -String email
        -BigDecimal salary
        -boolean active
        #Employee(String, String, String, String, String, BigDecimal, LocalDate, char[])
        ~normalizeUsername(String) String$
        +getEmployeeId() String
        +getUsername() String
        +getHireDate() LocalDate
        +getFullName() String
        +getPhone() String
        +getEmail() String
        +getSalary() BigDecimal
        +isActive() boolean
        +getRole() String*
        +hasPermission(Permission) boolean*
        +verifyPassword(char[]) boolean
        ~changePassword(char[]) void
        ~updateContact(String, String, String) void
        ~edit(Employee) void
        ~setSalary(BigDecimal) void
        ~deactivate() void
    }
```

## Owner

```mermaid
classDiagram
    class Owner {
        +Owner(String, String, String, String, String, BigDecimal, LocalDate, char[])
        +getRole() String
        +hasPermission(Permission) boolean
    }
```

## Manager

```mermaid
classDiagram
    class Manager {
        -Set~Permission~ PERMISSIONS$
        +Manager(String, String, String, String, String, BigDecimal, LocalDate, char[])
        +getRole() String
        +hasPermission(Permission) boolean
    }
```

## Cashier

```mermaid
classDiagram
    class Cashier {
        +Cashier(String, String, String, String, String, BigDecimal, LocalDate, char[])
        +getRole() String
        +hasPermission(Permission) boolean
    }
```

## Barista

```mermaid
classDiagram
    class Barista {
        +Barista(String, String, String, String, String, BigDecimal, LocalDate, char[])
        +getRole() String
        +hasPermission(Permission) boolean
    }
```

## Permission

```mermaid
classDiagram
    class Permission {
        <<enumeration>>
        MANAGE_BUSINESS
        MANAGE_EMPLOYEES
        MANAGE_SALARIES
        MANAGE_PRODUCTS
        MANAGE_RECIPES
        MANAGE_INVENTORY
        MANAGE_SUPPLIERS
        RECORD_PURCHASE
        PROCESS_SALE
        APPROVE_DISCOUNT
        APPROVE_REFUND
        PROCESS_REFUND
        PREPARE_ORDER
        MANAGE_EXPENSES
        VIEW_REPORTS
        EXPORT_DATA
        +values() Permission[]$
        valueOf(java.lang.String)
        -Permission()
    }
```

## Password

```mermaid
classDiagram
    class Password {
        -long serialVersionUID$
        -SecureRandom RANDOM$
        -byte[] salt
        -byte[] hash
        +Password(char[])
        +changePassword(char[]) void
        +verifyPassword(char[]) boolean
        +clear(char[]) void$
        -hashPassword(char[], byte[]) byte[]
    }
```

## AuthenticationService

```mermaid
classDiagram
    class AuthenticationService {
        -EmployeeManager employees
        -AppState state
        -Employee currentEmployee
        +AuthenticationService(EmployeeManager)
        +login(String, char[]) Employee
        +logout() void
        +getCurrentEmployee() Employee
        +authorize(AppState, Employee, Permission) Employee
        +checkPermission(Permission) boolean
        +requirePermission(Permission) void
        +changePassword(char[], char[]) void
    }
```

## EmployeeManager

```mermaid
classDiagram
    class EmployeeManager {
        -AppState state
        -AuthenticationService auth
        +EmployeeManager(AppState)
        ~getState() AppState
        ~setAuthenticationService(AuthenticationService) void
        -authentication() AuthenticationService
        -checkTarget(Employee, Employee) void
        -ownerCount() int
        -lookup(String) Employee
        -checkUniqueUsername(Employee, Employee) void
        +addEmployee(Employee, Employee) void
        +updateEmployee(Employee, Employee) void
        +deactivateEmployee(Employee, String) void
        +changeSalary(Employee, String, BigDecimal) void
        +findEmployee(String) Employee
        ~findByUsername(String) Employee
        +getActiveEmployees() List~Employee~
    }
```

## CoffeeShop

```mermaid
classDiagram
    class CoffeeShop {
        -String businessId
        -String name
        -String address
        -String phone
        -String email
        -String logoPath
        -StoreSettings settings
        +getBusinessId() String
        +getName() String
        +getAddress() String
        +getPhone() String
        +getEmail() String
        +getLogoPath() String
        +CoffeeShop()
        +CoffeeShop(CoffeeShop)
        +CoffeeShop(String, String, String, String, String, String, StoreSettings)
        ~replace(StoreSettings) void
        +setSettings(StoreSettings) void
        +getSettings() StoreSettings
        +copy() CoffeeShop
        +updateBusinessDetails(String, String, String, String, String) void
        +isOpen(LocalDateTime) boolean
    }
```

## StoreSettings

```mermaid
classDiagram
    class StoreSettings {
        -String currency
        -LocalTime openingTime
        -LocalTime closingTime
        -BigDecimal taxRate
        -BigDecimal maxCashierDiscount
        -int expiryWarningDays
        -String receiptFooter
        -boolean loyaltyEnabled
        +getCurrency() String
        +getOpeningTime() LocalTime
        +getClosingTime() LocalTime
        +getTaxRate() BigDecimal
        +getMaxCashierDiscount() BigDecimal
        +getExpiryWarningDays() int
        +getReceiptFooter() String
        +getLoyaltyEnabled() boolean
        +StoreSettings()
        +StoreSettings(String, LocalTime, LocalTime)
        +StoreSettings(String, LocalTime, LocalTime, BigDecimal, BigDecimal, int, String, boolean)
        +copy() StoreSettings
        +updateSettings(String, LocalTime, LocalTime, BigDecimal, BigDecimal, int, String, boolean) void
        +validateSettings() boolean
        +isLoyaltyEnabled() boolean
        -validate(String, LocalTime, LocalTime, BigDecimal, BigDecimal, int, String) void$
        -requireRate(BigDecimal, String) void$
    }
```

## BusinessService

```mermaid
classDiagram
    class BusinessService {
        -AppState state
        -AuthenticationService auth
        +BusinessService(AppState, AuthenticationService)
        +configureBusiness(CoffeeShop, Owner) CoffeeShop
        +updateBusiness(Employee, CoffeeShop) void
        +updateSettings(Employee, StoreSettings) void
    }
```

## Shift

```mermaid
classDiagram
    class Shift {
        -String shiftId
        -String employeeId
        -LocalDateTime startTime
        -LocalDateTime endTime
        -BigDecimal openingCash
        -BigDecimal closingCash
        +Shift()
        +Shift(String, String, BigDecimal, LocalDateTime)
        -Shift(String, String, BigDecimal, LocalDateTime, BigDecimal, LocalDateTime)
        +getShiftId() String
        +getEmployeeId() String
        +isClosed() boolean
        +getStartTime() LocalDateTime
        +getEndTime() LocalDateTime
        +getOpeningCash() BigDecimal
        +getClosingCash() BigDecimal
        +closeShift(BigDecimal, LocalDateTime) Shift
        +getWorkedMinutes() long
        +calculateExpectedCash(List~Transaction~) BigDecimal
        +calculateCashDifference(List~Transaction~) BigDecimal
    }
```

## ShiftService

```mermaid
classDiagram
    class ShiftService {
        -AppState state
        -AuthenticationService auth
        +ShiftService(AppState, AuthenticationService)
        -findOpen(String) Shift
        +openShift(Employee, BigDecimal) Shift
        +closeShift(Employee, BigDecimal) Shift
        -checkHistoryAccess(String) void
        +getActiveShift(String) Shift
        +getShiftHistory(String) List~Shift~
    }
```

## AuditLog

```mermaid
classDiagram
    class AuditLog {
        -String logId
        -String employeeId
        -Action action
        -String entityId
        -LocalDateTime timestamp
        +AuditLog()
        +AuditLog(String, String, Action, String, LocalDateTime)
        +getLogId() String
        +getEmployeeId() String
        +getAction() Action
        +getEntityId() String
        +getTimestamp() LocalDateTime
        +getDetails() String
    }
```

## AuditLog.Action

```mermaid
classDiagram
    class Action {
        <<enumeration>>
        SETUP
        DETAILS
        SETTINGS
        ADD
        EDIT
        DISABLE
        SALARY
        OPEN
        CLOSE
        PRICE
        PASSWORD
        +values() Action[]$
        valueOf(java.lang.String)
        -Action()
    }
```

## BusinessException

```mermaid
classDiagram
    class BusinessException {
        -BusinessCode code
        +getBusinessCode() BusinessCode
        +BusinessException(BusinessCode)
        +validateId(String) String$
        +validateText(String) String$
        +validateAmount(BigDecimal) BigDecimal$
    }
```

## BusinessException.BusinessCode

```mermaid
classDiagram
    class BusinessCode {
        <<enumeration>>
        INVALID_INPUT
        SETUP_COMPLETE
        INVALID_LOGIN
        SESSION_REQUIRED
        ACCESS_DENIED
        DUPLICATE_ACCOUNT
        NOT_FOUND
        LAST_OWNER
        SHIFT_OPEN
        NO_SHIFT
        SHIFT_CLOSED
        HASH_FAILURE
        SAVE_FAILED
        INTEGRATION_FAILURE
        +values() BusinessCode[]$
        valueOf(java.lang.String)
        -BusinessCode()
    }
```

## AppState

```mermaid
classDiagram
    class AppState {
        -List~Employee~ employees
        -List~Shift~ shifts
        -List~AuditLog~ auditLogs
        -IdGenerator idGenerator
        -CoffeeShop coffeeShop
        +AppState()
        +AppState(Map~IdGenerator.Category, Integer~)
        +getCoffeeShop() CoffeeShop
        +getEmployees() List~Employee~
        +getShifts() List~Shift~
        +getAuditLogs() List~AuditLog~
        +setCoffeeShop(CoffeeShop) void
        +addEmployee(Employee) void
        +addShift(Shift) void
        +replaceShift(Shift, Shift) void
        +addAuditLog(AuditLog) void
        +log(Employee, Action, String) void
        +nextId(Category) int
    }
```

## IdGenerator

```mermaid
classDiagram
    class IdGenerator {
        -EnumMap~Category, Integer~ lastIssued
        +IdGenerator()
        +IdGenerator(Map~Category, Integer~)
        +nextId(Category) int
        +snapshot() Map~Category, Integer~
    }
```

## IdGenerator.Category

```mermaid
classDiagram
    class Category {
        <<enumeration>>
        CUSTOMER
        EMPLOYEE
        SUPPLIER
        PRODUCT
        STOCK_BATCH
        STOCK_MOVEMENT
        TABLE
        TABLE_SESSION
        ORDER
        TRANSACTION
        TRANSACTION_LINE
        RECEIPT
        KITCHEN_TICKET
        SHIFT
        LOYALTY_MOVEMENT
        AUDIT_LOG
        +values() Category[]$
        valueOf(java.lang.String)
        -Category()
    }
```
