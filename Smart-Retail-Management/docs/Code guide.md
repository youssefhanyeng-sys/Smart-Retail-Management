# Code guide

How to read this code with what the course teaches. The application does exactly what it did
before; only the way the code is written changed.

## Where each course topic is used

| Course topic | Where to look |
|---|---|
| Classes, private fields, constructors, getters | `product/Product.java`, `store/Cart.java` |
| Inheritance, `super`, overriding | `product/MenuItem.java` extends `UnitProduct`, which extends `Product`; `Owner`, `Manager`, `Cashier`, `Barista` extend `Employee` |
| Abstract classes | `authentication_and_security/Employee.java`, `ui/gui/BackOfficeScreen.java` |
| Interfaces | `payment/PaymentMethod.java`, `persistence/DataStore.java`, `authentication_and_security/PermissionCheck.java` |
| Polymorphism | `payment/CashPayment.java`, `CardPayment.java`, `DigitalWalletPayment.java` |
| `instanceof` then a cast | `store/Workspace.java` (sales and returns in one transaction list) |
| `switch` with `case` and `break` | `ui/console/BackOfficeConsole.java` |
| Exceptions, several `catch` blocks, `finally` | `persistence/BackupManager.java`, `persistence/CsvFileHandler.java` |
| Our own exception class | `business_errors/BusinessException.java` |
| Threads, `synchronized` | `persistence/StateCoordinator.java`, `util/IdGenerator.java` |
| Event handling | the `addActionListener` calls in `ui/gui` |

## How one button works

1. The screen (for example `ui/gui/POSScreen.java`) reads the fields and calls the store.
2. The store class (`store/LiveStore.java`, `BackOffice.java` or `Accounts.java`) checks who is
   signed in and runs the services.
3. The change is saved in three steps:

```java
synchronized (state) {                      // one change at a time
    AppState data = state.startChange();    // 1. take a private copy
    data.addCustomer(customer);             // 2. change the copy
    state.saveChange(data);                 // 3. check it and save it
}
```

If something goes wrong in the middle, the copy is forgotten and the shop keeps its old data.

## Lists

Lists are searched and filtered with a normal `for` loop. Sorting uses a `Comparator` written as
an anonymous class: `compare` returns a negative number when `first` goes before `second`.

```java
sorted.sort(new Comparator<StockItem>() {
    @Override
    public int compare(StockItem first, StockItem second) {
        return first.getName().compareToIgnoreCase(second.getName());
    }
});
```

## The arrow `->`

The arrow is used the way the event lecture uses it: a short way to write an object of an
interface with one method. `button.addActionListener(event -> refresh())` means "when the button
is pressed, call `refresh()`".

## Small interfaces in `ui/gui`

| Interface | What it is for |
|---|---|
| `SessionSource` | gives a screen the employee who is signed in |
| `SettingsSource` | gives a screen the store settings |
| `ReceiptSource` | gives the list of receipts |
| `ReceiptViewer` | shows a receipt |
| `ConfirmQuestion` | asks a yes or no question |
| `MessageListener` | shows a message |
| `SettingsListener` | is told when the first settings are saved |

## Still outside the course files

- The windows use Swing. The lectures use JavaFX, but the idea of events and handlers is the same.
- `ArrayList`, `HashMap`, `BigDecimal` and `Files`. Money uses `BigDecimal` because `double` makes
  rounding mistakes.
- `SwingWorker` in a few screens runs slow work on another thread so the window does not freeze.
- Two short methods use reflection: `Theme.install` (loads the look and feel if its library is
  there) and `StaffConsole.isTerminal` (works on Java 21 and later).
- The test programs (`*Test.java`) still use some newer Java.
