# Smart Retail Management & Point of Sale System

**OOP Course Project 07 | Java SE**

A configurable retail management and point-of-sale application for supermarkets, coffee shops, clothing stores and general retail businesses. A first-run setup wizard configures the business type, store name, currency, product fields, menus and checkout workflows.

## Project specification

Read the [complete course project specification](docs/PROJECT_SPECIFICATION.md), transcribed from the provided course PDF, before implementing a feature.

### Users

- **Store Manager:** Products, inventory, suppliers, employee permissions and financial reports.
- **Cashier:** Sales, payments, receipts and authorized returns.

### Core architecture

| Entity | Required behavior or specialization |
| --- | --- |
| BusinessProfile | SupermarketProfile, CoffeeShopProfile, ClothingStoreProfile, GeneralStoreProfile |
| Product (abstract class) | UnitProduct, WeightedProduct; quantity validation and price calculation |
| Inventory Manager | Stock, purchase costs, batches, expiry dates, reorder levels |
| Employee | Manager, Cashier |
| Transaction | Sale, Purchase, Return |
| Supplier | Supplier management |
| PaymentMethod (interface) | Cash/external payments |
| Reporting Engine | Sales, expenses, cost of goods sold and profit |

### Core requirements checklist

This is the required scope, not a claim that features are already implemented.

- [ ] First-run setup and saved business profile
- [ ] Product and inventory management, purchases and stock/expiry alerts
- [ ] Point of sale, discounts, payments, change, receipts and valid returns
- [ ] Employee role-based access control
- [ ] Financial reports
- [ ] File-system persistence for all required data
- [ ] Encapsulation, abstraction, inheritance and polymorphism
- [ ] Fully functional console application
- [ ] Source code and printed documentation, including team names, IDs, sections and complete UML class diagram

### Optional bonus features

Adaptive Java Swing/JavaFX desktop GUI, USB barcode scanner support, customer loyalty, intelligent stock replenishment and optional SQLite integration. Complete the core requirements first.

## Team Git collaboration guide

## How to Push Your Changes to GitHub

After finishing your work, open the terminal inside the project folder. Make sure you are on the `main` branch.

### Step 1: Add all changes
```
git add .
```

Adds all new, modified, and deleted files, except ignored files.

### Step 2: Commit your changes
```
git commit -m "Update project"
```

Commits all staged changes. You can replace `"Update project"` with a message describing your work.

### Step 3: Pull the latest changes
```
git pull origin main
```

Gets your teammates' latest changes from GitHub.

### Step 4: Push your changes
```
git push origin main
```

Uploads your committed changes to the main branch on GitHub.

### Quick Commands
```
git add .
git commit -m "Update project"
git pull origin main
git push origin main
```

### Important Team Rules

- Always pull before starting your work.
- Check `git status` before committing.
- Write meaningful commit messages.
- Do not upload unnecessary IDE settings or sensitive files.
- If any command fails or a merge conflict occurs, resolve it before continuing.
- Never use force push on the main branch.

## Alternative workflow: Feature branches and pull requests

The numbered sections below describe an alternative workflow for changes that require review. Use the direct-to-main guide above when the team agrees to push directly to main and repository permissions allow it.

## 1. First-time setup

1. Install [Git](https://git-scm.com/downloads) and create a [GitHub account](https://github.com/signup).
2. Ask the repository owner to invite you as a collaborator and accept the invitation. Anyone can clone this public repository, but only authorized collaborators can push to it.
3. Open Git Bash, PowerShell or the VS Code terminal. Configure Git with your own details:

```bash
git config --global user.name "Your Name"
git config --global user.email "your-github-email@example.com"
```

Use an email verified on your GitHub account, or your GitHub-provided no-reply email for privacy.

4. Clone the repository (only once):

```bash
git clone https://github.com/youssefhanyeng-sys/Smart-Retail-Management.git
cd Smart-Retail-Management
```

If prompted to sign in when pushing, use Git Credential Manager's browser sign-in or an appropriate personal access token. GitHub account passwords cannot authenticate HTTPS Git pushes. Never share a token.

## 2. Before starting work — Pull

Open the project folder in your terminal. Save or commit any unfinished work before switching branches.

```bash
git switch main
git pull --ff-only origin main
git switch -c feature/your-task
```


## 4. Merge your code — Pull request

1. Open the [repository](https://github.com/youssefhanyeng-sys/Smart-Retail-Management).
2. Click **Compare & pull request**, or open **Pull requests > New pull request**.
3. Select `main` as the base branch and your feature branch as the compare branch.
4. Explain what you changed and create the pull request.
5. Ask a teammate to review it and merge after review and testing.
6. Update your local main branch after the merge:

```bash
git switch main
git pull --ff-only origin main
```

## 5. Update your feature branch

If teammates merged changes into main while you were working, commit your own changes first, then run the following while on your feature branch:

```bash
git fetch origin
git merge origin/main
git push
```

If your branch has not been pushed before, use `git push -u origin feature/your-task` instead.

## 6. Troubleshooting

### Merge conflicts

Run `git status` to find conflicting files. Open them in your editor, agree on the correct changes with your teammate, and remove the conflict markers (`<<<<<<<`, `=======`, `>>>>>>>`). Test the resolved code, then run:

```bash
git add .
git commit -m "Resolve merge conflicts"
git push
```

To cancel an unfinished merge, use `git merge --abort`.

### Push rejected (non-fast-forward)

If someone updated your remote feature branch, commit your local work first, then run `git pull --no-rebase` while on that feature branch. Resolve any conflicts and push again. Never force-push over a teammate's work.

If your local main branch has diverged, stop and ask the team before proceeding; do not reset or force-push it.

### Permission denied

Check that you accepted the invitation and authenticated with the correct GitHub account. Check the remote using `git remote -v`.

## 7. Git cheat sheet

| Command | Purpose |
| --- | --- |
| `git clone <url>` | Download the project for the first time |
| `git pull` | Retrieve and integrate remote changes |
| `git status` | Check current branch and changed files |
| `git switch -c <branch>` | Create and switch to a new branch |
| `git add .` | Stage changes in the current directory and its children |
| `git commit -m "message"` | Save staged changes locally |
| `git push` | Upload commits to GitHub |
| `git branch` | List local branches |

## 8. Team rules

- Pull the latest main before starting a task.
- When using the feature-branch workflow, use your own feature branch and a pull request to merge into main.
- Communicate before editing files another teammate is working on.
- Commit small changes with meaningful messages and test before pushing.
- Never commit passwords, API keys, private data, or generated build output (including .class files).
- Never force-push to main or overwrite teammates' work.
- Track bugs and tasks in [GitHub Issues](https://github.com/youssefhanyeng-sys/Smart-Retail-Management/issues).

## Project setup

The Java starter project is located in [Smart-Retail-Management/](Smart-Retail-Management/), with its entry point at [src/App.java](Smart-Retail-Management/src/App.java). Open the repository in IntelliJ IDEA (the module already lists `lib/flatlaf-3.8.jar`) or the `Smart-Retail-Management` folder in VS Code (it picks up `lib/*.jar` by itself), with JDK 21 or newer.

### Build and run from a terminal

From the `Smart-Retail-Management` folder (on macOS or Linux, use `:` instead of `;` in the class path):

```
javac -d out -cp lib/flatlaf-3.8.jar @(Get-ChildItem -Recurse src -Filter *.java | % FullName)   # PowerShell
java -cp "out;lib/flatlaf-3.8.jar" App --gui --demo
```

- `App` or `App --console`: the console till; `App --gui`: the desktop window. Both use the `data` folder (`--data-dir PATH` for another one).
- `--demo` (with or without `--gui`): the same app on a separate `demo-data` folder, filled with a sample coffee shop the first time. Sign in as `owner`, `manager`, `cashier` or `barista`, password `demo1234`. Delete `demo-data` to start the sample again.
- FlatLaf gives the window its modern look. Without the jar on the class path the app still runs, in the system look.
- Tests are classes ending in `Test` with a `main` method; run them with `java -ea`.

### Using the desktop window

Sign in on **Staff sign in**. Owners and managers land on **Today**, cashiers on the **Till** and baristas on the **Kitchen** board. The left bar only shows the screens the role can use (see [docs/GUI and store UML.md](Smart-Retail-Management/docs/GUI%20and%20store%20UML.md)).

- **Till**: open your shift first (cash in the drawer and your password). Add items, pick takeaway or dine in with a table, find or register the customer, and choose one discount or the customer's loyalty points. A discount that needs approval asks a manager to sign in at payment.
- **Receipts**: find a receipt by number or customer name, then print it, save a text copy or refund lines with a manager's approval.
- **My shift**: see what the drawer should hold and close the shift with the counted cash.
- **Today, Reports, Suppliers, Staff shifts, Shop details**: the back office. Reports has the sales-by-day chart, the profit and loss statement, best sellers and expenses. Shop details also sets what one loyalty point is worth.
- Escape closes a dialog without doing anything; Enter confirms.

