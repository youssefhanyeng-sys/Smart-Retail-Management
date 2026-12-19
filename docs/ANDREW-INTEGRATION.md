# Andrew’s integration checklist

## Run the local startup work

Use JDK 21 or newer from `Smart-Retail-Management/src`. These commands build the entry point and its dependencies while the employee subclasses await their base class.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java pos_tests/AppStartupTest.java pos_tests/ConsoleUITest.java
java -cp ../build pos_tests.AppStartupTest
java -cp ../build pos_tests.ConsoleUITest
java -cp ../build App --console --data-dir ../build/practice-store
java -cp ../build App --gui --data-dir ../build/practice-store
java -cp ../build App --demo
```

The first two app launches share the practice store. Use the same absolute data path if switching working directories. The default is `data` under the working directory. The demo uses memory only and supports sample phone `01000000000`. Keep real customer and employee data out of Git.

## Console practice

The normal console displays the configured hours, public catalog and table feed. A menu listing does not reserve stock. Choose 4 to create the owner account on a new store, or to sign in. See "Running a real store" below.

Launch with `--demo` and use fictional details. The session uses its own managers and generated staff identities. All payments and approvals are simulated. Closing the process discards the session. The training menu uses EGP and zero tax.

| Option | Practice |
| --- | --- |
| 1, 2 | Quick guest or member coffee paid in cash |
| 3, 11 | Table feed in text or in a separate Swing window |
| 4 | Build a takeaway basket, customize drinks, edit quantities, remove lines, apply a 10% offer and pay by cash, card or wallet |
| 5 | Register, enroll, find and edit customers |
| 6 | Advance a ticket through preparation, ready and delivery |
| 7 | Inspect orders and reprint a receipt |
| 8 | View stock, receive ingredients, toggle product availability and search the menu |
| 9 | Review session sales, refunds, net payments and ingredient costs |
| 10 | Return quantities from a delivered order with simulated approval. Points follow retained spending. Served food stays out of inventory. |

For a quick walkthrough, choose 2, enter the sample phone, buy two coffees and tender 110. Check the 10 EGP change and 10 points. Choose 6 and advance ticket 1 three times. Choose 10 to return one unit from receipt 1, line 1. The remaining sale is 50 EGP and the member retains five points.

## Swing training POS

Run `App --gui --demo` for a separate in-memory till. The training window opens directly on the POS and never loads the shop directory. Home shows the session totals. Returning to Training POS preserves the current basket. Regular `--gui` opens the staff screens only after sign-in.

Choose Guest or Sample Customer. Search by name or SKU, filter by category, then click a product to choose quantity, size, extras and instructions. Select a basket row to edit its quantity or remove it. Changes to quantities or customer invalidate an earlier discount. Apply the simulated approval after finishing the order.

To reproduce the desktop test, select Sample Customer, add two large coffees with an extra shot each and one cookie, then apply 10% off. The total is 157.50 EGP. Enter 200 in cash to preview 42.50 EGP change. A successful payment opens the receipt. Last receipt reprints it without charging again. Card and wallet payments use a simulated approval checkbox.

Run these commands from the source directory with a graphical desktop.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java ui/console/POSScreenTest.java
java -ea -cp ../build ui.console.POSScreenTest
java -cp ../build App --gui --demo
```

## Running a real store

Without `--demo`, the console and the window work on the saved store. On a new store, finish the setup, then create the owner account (console option 4, or the button on Staff sign in). The owner then sets the store up:

| Step | Console (after sign-in) | Window |
| --- | --- | --- |
| Shop name and address for receipts | 7 Shop details | Shop details |
| Starter categories (Hot drinks, Cold drinks, Pastries, Packaged goods) | 6, then 2 | Menu setup, Categories tab |
| Stock items in grams, millilitres or pieces | 6, then 3 | Stock, New stock item |
| Deliveries (quantity, cost of one unit, expiry for perishables) | 6, then 4 | Stock, Record a delivery |
| Items sold by the piece, linked to a stock item counted in pieces | 6, then 5 | Menu setup, Item tab |
| Drinks with a recipe for each size | 6, then 6 | Menu setup, Drink tab |
| Staff accounts | 5 Staff | Staff |

Owners add any role. Managers add cashiers and baristas, reset their passwords and deactivate them. Cashiers sell and start refunds. A manager or the owner approves a refund with their own password. The owner may approve their own refund. Everyone else needs a second person. Refunds do not put items back into stock.

## Training customers

Launch `App --gui --demo`. Use Customers in the sidebar or Find customer on the till. Search by part of a name or phone number. The number beside the name is the customer ID. Use fictional details. This directory and its history exist only for the current training session.

New customer and Edit profile share the customer manager's validation. Names use English letters and spaces. Enter an 11-digit Egyptian mobile number and a valid email. You can enroll at registration or later. Use for order connects the selected customer to the current basket. Use guest removes the link. A change of customer or pickup name clears any earlier discount approval. A successful checkout resets the next basket to Guest.

The order history uses the customer ID, so two customers with the same name have separate records. Paid and refunded amounts appear separately. Old receipts keep their original names. The training shop updates loyalty tiers using retained spend on purchases that earned points. It does not grant or reverse points on sales made before enrollment.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java ui/gui/CustomerScreenTest.java ui/console/CustomerIntegrationTest.java ui/console/POSScreenTest.java
java -ea -cp ../build ui.gui.CustomerScreenTest
java -ea -cp ../build ui.console.CustomerIntegrationTest
java -ea -cp ../build ui.console.POSScreenTest
```

## Training orders

Start `App --gui --demo` and open Orders. A basket containing items appears as a draft. Resume draft returns to the same basket and keeps its customer and discount. New order opens the till when there is no basket. The training till supports one active draft at a time.

Filter by status and search by order number, receipt number or part of a pickup name. Order and receipt numbers can differ. Show all resets the filters. Reopening Orders refreshes the kitchen status and refunded amounts.

Cancel draft asks for confirmation. A cancelled draft stays in this session's history with no charge or receipt. Clearing a nonempty basket from the POS records the same cancellation. Paid orders are read-only. View receipt opens the original receipt and Open kitchen takes you to the preparation queue. Refunds are shown separately from the original charge.

Run the order checks from the source directory. The desktop POS test exercises both cancellation choices.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java ui/gui/OrderManagementScreenTest.java ui/console/POSScreenTest.java ui/console/CustomerIntegrationTest.java
java -ea -cp ../build ui.gui.OrderManagementScreenTest
java -ea -cp ../build ui.console.POSScreenTest
java -ea -cp ../build ui.console.CustomerIntegrationTest
```

## Training returns

Launch `App --gui --demo`. Select **Return items** from a completed order or open **Returns** and search by receipt, sale or order number. Deliver drinks in Kitchen first. Cookie-only orders are completed at checkout.

1. Enter whole quantities in the **Return qty** column for one or more items. Leave the other rows at zero.
2. Enter a reason and select **Review refund**. Check the amount, included tax, payment method and loyalty reversal.
3. Cancel to keep the sale unchanged or select **Simulate manager approval**. This action posts one training return for the selected lines. The till uses the original tender. No food goes back into inventory.

The history shows each refund and the remaining quantities. The original receipt stays unchanged. Customer history and Orders show refunded totals separately. A quote becomes invalid after another return against that sale. Training records disappear on exit and no external payments are processed.

Run from the source directory. The last command needs a graphical desktop.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java ui/gui/ReturnManagementScreenTest.java ui/console/RefundIntegrationTest.java ui/console/POSScreenTest.java
java -ea -cp ../build ui.gui.ReturnManagementScreenTest
java -ea -cp ../build ui.console.RefundIntegrationTest
java -ea -cp ../build ui.console.POSScreenTest
```

## Training reports

Run `App --gui --demo`, pay for an order and open **Reports**. Both dates are inclusive. Press Enter or **Apply** after editing a date. **Today** resets the range. The chart shows days with posted activity. A later refund appears on its own date and can make a day negative.

Net sales exclude tax and deduct discounts and refunds before tax. Gross profit deducts recorded costs. Served food stays out of stock after a refund, so that cost remains. The Payments tab and console totals include tax. Products are grouped by product ID across variants. Drafts and declined payments never enter the report.

**Export CSV** creates a new UTF-8 file from the displayed snapshot. Filter the Group column to Summary, Day, Product or Payment to avoid double counting. The export omits customer details and payment references. Exported files survive closing the training session.

The training adapter in `reporting.training` uses posted sales and returns. Live reports need the authenticated reporting engine, expense and waste data, and separate VIEW_REPORTS and EXPORT_DATA checks.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java pos_tests/TrainingReportsTest.java ui/gui/ReportsScreenTest.java ui/console/POSScreenTest.java
java -ea -cp ../build pos_tests.TrainingReportsTest
java -ea -cp ../build ui.gui.ReportsScreenTest
java -ea -cp ../build ui.console.POSScreenTest
```

## Receipt history

In `--gui --demo`, checkout opens Receipts with the latest issued snapshot selected. Last receipt opens the same screen. Use Back to POS to resume an unpaid basket. The history is scoped to this training session. No real store data is read.

Search by exact receipt, sale or order number, or by part of a customer name. Show all restores newest-first order. The preview uses the original receipt, including discounts, tax, payment and change. Opening a receipt never posts another sale.

Print opens a system printer dialog. Print to console uses the existing receipt service. Save text creates a new UTF-8 file and refuses to replace an existing file. Files you export remain on disk after the training session ends. Use fictional training data.

The screen test renders a printable page in memory, simulates printer errors and checks export in a temporary directory. It does not submit a physical print job.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java ui/gui/ReceiptScreenTest.java pos_tests/ReceiptServiceTest.java ui/console/POSScreenTest.java
java -ea -cp ../build ui.gui.ReceiptScreenTest
java -ea -cp ../build pos_tests.ReceiptServiceTest
java -ea -cp ../build ui.console.POSScreenTest
```

## Kitchen training

Use `--gui --demo` and pay for an order containing a coffee. Choose Kitchen in the sidebar. The training POS and kitchen share one KitchenService. The board refreshes on entry, after each action and when you select Refresh queue. It shows pickup details, items, options and notes. Check the order number when two customers share a name.

1. Select Start preparation to assign the training barista and move a waiting order to Preparing.
2. Select Mark ready to move it to Ready.
3. Select Mark delivered to complete the order and remove it from the open queue.

Cookie-only sales complete at checkout. A mixed order stays together on one ticket. The training queue is discarded on exit. Real staff access remains disabled until authentication is integrated.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java pos_tests/KitchenServiceTest.java ui/gui/KitchenScreenTest.java ui/console/POSScreenTest.java
java -ea -cp ../build pos_tests.KitchenServiceTest
java -ea -cp ../build ui.gui.KitchenScreenTest
java -ea -cp ../build ui.console.POSScreenTest
```

## Swing navigation

Run `App --gui` using the same data directory as the console. First run opens store setup. An existing publication with missing settings stays on the home screen for review. A configured store offers Home, Menu and Tables in one window. Press Enter in the search box to filter by name. Show all clears the filter. Selecting Menu again refreshes the catalog from the shared coordinator.

MainFrame registers cards with ScreenController. A route needs a registered card and a successful access check. The normal window still uses the guest session. Training uses isolated Cashier, Manager, Barista and Owner objects with generated passwords. The owner role handles report export because managers only have report viewing rights.

For a staff window, create one AuthenticationService per EmployeeManager and pass that same service to `ScreenController.staff` and `LoginScreen`. Register LOGIN with `login::clearFields`. Sign-in runs off the Swing event thread. Staff screens stay locked until the result is accepted on the original login screen. Owner, manager, cashier and barista land on Owner, Reports, POS and Kitchen respectively, with Home as the fallback for an unregistered route. Call `controller.logout()` to return home. Services still enforce their own permissions.

Run `ui.gui.LoginScreenTest` with assertions enabled to exercise all four roles against in-memory employees. Live startup still needs a first-owner form and a staff session that follows coordinator updates. Shift file storage remains pending.

## Employee storage and restart

Schema 2 adds `employees.csv` and stores audit details in `audit_logs.csv`. Schema 1 snapshots and backups load with an empty staff list and retain legacy audit slots. The next successful save writes schema 2. Use the updated application for schema 2 stores.

Each employee row stores the role, canonical ID, username, contact details, salary, hire date, active flag and a versioned password verifier. The verifier uses Mina's PBKDF2-HMAC-SHA256 implementation with 600,000 iterations, a random 16-byte salt and a 32-byte derived key. Base64 encodes the binary fields. No session or plaintext password is written. The reader accepts only known role classes and the supported verifier format.

Protect the entire store and backup directories from other users. Employee CSV files have owner-only permissions on supported filesystems. The CSV contains readable personal information and salary data. Snapshot checksums detect corruption but anyone with write access to the whole store could replace the files and checksums. Restoring a backup also restores its account status and earlier password verifiers. Review access before using a restored store.

Run staff changes inside `StateCoordinator.update` using an EmployeeManager and AuthenticationService bound to the candidate. Authenticate against that candidate before a protected operation. A session bound to a detached snapshot cannot authorize writes to a different state. Every new process starts signed out.

From the source directory run the following regression. It uses a temporary shop and starts a second JVM automatically.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . persistence/EmployeePersistenceTest.java
java -ea -cp ../build persistence.EmployeePersistenceTest
```

Run these from the source directory. MainFrameTest needs a graphical desktop. It uses an off-screen window and a temporary data directory.

```powershell
javac --release 21 -encoding UTF-8 -d ../build -sourcepath . App.java pos_tests/ScreenControllerTest.java ui/gui/MainFrameTest.java
java -ea -cp ../build pos_tests.ScreenControllerTest
java -ea -cp ../build ui.gui.MainFrameTest
```

## Progress and sequence

1. Core persistence is on main. Use one StateCoordinator around FileDataStore. Read detached snapshots with getCurrentState(). Make related changes together in update(), using the candidate for IDs and daily numbers. Print receipts only after update returns successfully. Test failures with a temporary store.
2. App, ConsoleUI, MainFrame and SetupScreen have local startup work. First-run settings cover currency, hours, tax, cashier discount limit, expiry warning, receipt footer and loyalty. Owner creation and business identity still need the business and authentication APIs. Existing stores without settings require review. Never reset them automatically.
3. Employee and audit persistence and restart login are tested. Next, add shift persistence and first-owner creation during setup. Connect staff login to MainFrame and ConsoleUI. Keep service authorization checks in place when adding role menus and OwnerDashboard.
4. POSScreen, CustomerScreen, CustomizationDialog, CheckoutDialog, ReceiptScreen and KitchenScreen use the same training shop implementation as the console. Real checkout, customer updates and preparation still need authorized updates through StateCoordinator. Supply authorized stored receipts after authentication is available. TableManagementScreen is integrated as a read-only public view.
5. OrderManagementScreen, ReturnManagementScreen and ReportsScreen are connected to the training till. Live returns require authenticated cashier and manager identities and persistent posting. Complete ManagementScreen, ProductManagementScreen, InventoryManagementScreen, EmployeeManagementScreen, SupplierManagementScreen, PurchaseManagementScreen, ExpenseManagementScreen, SettingsScreen and ShiftManagementScreen as their services become available.

AppState, DataStore, FileDataStore, CsvFileHandler, SettingsFileHandler, BackupManager and StateCoordinator have working implementations. Extend snapshots and round-trip tests when pending models land. Joe’s IdGenerator is integrated. Mohamed’s notifications remain deferred.
