# 07. Smart Retail Management & Point of Sale System

Source: OOP_Project_07_Retail_Management_Concise.pdf (course project specification). The following is a Markdown transcription of the supplied brief.

## Description

- A Java SE application for managing sales, inventory, purchases and business performance in supermarkets, coffee shops, clothing stores and general retail businesses. A first-run setup wizard selects the business type and configures the system for its daily operations.

## Users of the System

- **Store Manager:** Manages products, inventory, suppliers, employee permissions and financial reports.
- **Cashier:** Processes sales, payments, receipts and authorized returns.

## Core Entities & System Architecture

- **BusinessProfile (Polymorphic Hierarchy):** SupermarketProfile, CoffeeShopProfile, ClothingStoreProfile and GeneralStoreProfile define default categories, product attributes, checkout options and interface configuration.
- **Product (Abstract Class):** UnitProduct and WeightedProduct implement different quantity validation and price calculation methods.
- **Inventory Manager:** Tracks stock, purchase costs, batches, expiry dates and reorder levels.
- **Employee & Transaction (Polymorphic Hierarchies):** Manager/Cashier and Sale/Purchase/Return transactions implement role-specific and transaction-specific behavior.
- **Supplier, PaymentMethod (Interface), and Reporting Engine:** Manage suppliers, cash/external payments, receipts and business statistics.

## Functional Requirements & Rules

- **First-Run Setup:** Select business type, store name and currency; save the profile and apply business-specific menus, product fields and checkout workflows.
- **Product & Inventory Management:** Add, edit and search products; record purchases, update stock and generate low-stock/expiry alerts.
- **Point of Sale & Returns:** Calculate totals, discounts and change; issue receipts, deduct sold stock and restore eligible returned items. Prevent invalid sales and excessive refunds.
- **Access Control & Reports:** Restrict operations by employee role; display sales, expenses, cost of goods sold and profit.
- **File System Persistence:** Save and load business settings, products, inventory, employees, suppliers and transactions.

## Bonus & Innovation Features

- **Adaptive Desktop GUI (Java Swing / JavaFX):** Supermarket barcode-oriented checkout, coffee shop menu tiles and order options, and clothing store size/color selection, all using the same core engine.
- USB barcode scanner support, customer loyalty, intelligent stock replenishment and optional SQLite integration.

## Common Requirements & Course Deliverables

- Implement encapsulation, abstraction, inheritance and polymorphism using modular PROCs and clean Java conventions.
- Deliver a fully functional console application (GUI optional); bonus features count only after core requirements are complete.
- Submit source code softcopy and printed documentation containing project name, team members’ names, IDs and sections, and a complete UML class diagram.
