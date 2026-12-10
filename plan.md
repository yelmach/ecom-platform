# Buy-02 development roadmap

## Phase 1 — Product search and filtering

Create a feature branch from current `main`. Deliver Product Service, MongoDB, and Angular changes in one PR. Staging is deferred. [Buy-02 requirements](docs/subjects/4-buy-02.md)

### 1. Add categories

- [x] Add `category` to the existing product document and API. Define the fixed options in Product Service: Phones, Tablets, Laptops, Desktop PCs, Monitors, Keyboards, mouse, Audio, Storage, Networking, and Accessories. Use stable lowercase IDs, including `desktop-pcs` and `mouse`.
- [x] Require a valid category on create and validate it when supplied on update. Preserve it on media-only updates. Keep legacy products under **All categories** and display **Uncategorized** where needed.

### 2. Extend `GET /products`

- [x] Add `q`, `category`, `minPrice`, `maxPrice`, and `sort`. Keep `content` and `page`, zero-based paging, and a default size of **20**. Accept explicit sizes from 1 to 100. Keep seller listing and product details as they are.
- [x] Search the title only. Trim and escape the query, then match it as a case-insensitive word prefix. Treat multiple words as a phrase: `mechanical key` matches “Mechanical Keyboard.”
- [x] Combine one exact category and optional inclusive price bounds in MongoDB. Allow `newest` (default), `priceAsc`, and `priceDesc`. Break ties by product ID and use the same filters for counting. Check query plans and add useful indexes.
- [x] Return `400` for invalid filters or pagination and an empty page for valid queries with no matches.

### 3. Update Angular

- [x] Match the shop and seller forms to the backend API. Make the design clear, responsive, and accessible.

### 4. Add tests

- [x] Add tests for the backend and frontend changes in this phase.

## Phase 2 — Order service setup and database design

Set up one `order-service` for Cart and Orders. Implement their endpoints and business logic in the next phase.

### 1. Scaffold the service

- [x] Create `backend/order-service` using the Product Service Maven wrapper, Java 21, Spring Boot parent, and Spring Cloud BOM versions. Keep cart and order code in separate packages.
- [x] Add these Maven dependencies:
  - `org.springframework.boot:spring-boot-starter-webmvc` for REST endpoints.
  - `org.springframework.boot:spring-boot-starter-validation` for request validation.
  - `org.springframework.boot:spring-boot-starter-data-mongodb` for MongoDB.
  - `org.springframework.boot:spring-boot-starter-actuator` for health checks.
  - `org.springframework.cloud:spring-cloud-starter-netflix-eureka-client` for service discovery.
  - `org.springframework.boot:spring-boot-starter-webmvc-test` with test scope.
- [x] Configure the Spring Boot Maven plugin and the same JaCoCo XML reporting as Product Service.

### 2. Provision MongoDB

- [x] Reuse the existing MongoDB instance. Set `MONGO_ORDER_DATABASE=order_db`. Create the collections and indexes on fresh or existing MongoDB volumes, with setup safe to run again.

| Collection | Initial fields (MongoDB types) | Indexes |
| --- | --- | --- |
| `carts` | `_id` ObjectId, `buyerId` string, `items` array of documents with `productId` string and `quantity` int32, `createdAt` date, `updatedAt` date | Unique `buyerId` for one cart per buyer |
| `orders` | `_id` ObjectId, `buyerId` string, `items` array of embedded order items, `status` string, `totalAmount` Decimal128, `deliveryAddress` string, `createdAt` date, `updatedAt` date | `buyerId` ascending + `createdAt` descending for buyer history |

- [x] Define each order item with `productId` string, `sellerId` string, `productName` string, `category` string (category ID), `quantity` int32, and `unitPrice` Decimal128. These fields will capture the checkout snapshot when the Orders API is implemented.
- [x] Store the full delivery address entered by the buyer in one free-text field at checkout. Skip address format and postal validation.
- [x] Use existing user and product IDs for references. Map dates to Java `Instant` and monetary amounts to `BigDecimal`. All monetary amounts are in USD. Define status values and history, total calculation, and seller grouping in the feature phase.

### 3. Connect the service

- [x] Register `order-service` with Eureka. Add `ORDER_SERVICE_PORT=6205` and `MONGO_ORDER_DATABASE=order_db` to both env templates and set them in each environment's active configuration.
- [x] Add a Dockerfile and the service to `docker-compose.dev.yml` and `docker-compose.yml`. Use `/actuator/health` for Compose health checks, wait for MongoDB and discovery, and keep the production service on the internal network.
- [x] Route `/cart`, `/cart/**`, `/orders`, and `/orders/**` to `lb://ORDER-SERVICE` in Gateway. Keep those routes authenticated and reuse its verified `X-User-Id` and `X-User-Role` headers. Add both prefixes to the Angular dev proxy and production Nginx API proxy.
- [x] Add the service to `Makefile` verification, SonarQube source and report paths, and the Jenkins main-branch GHCR image list. Use the existing release process.

### 4. Verify the setup

- [x] Run `make verify`. Confirm Actuator reports `UP`, Eureka lists the service, and MongoDB has both collections and indexes after a restart.
- [x] Check that both API prefixes reject unauthenticated requests and that authenticated requests reach Order Service. An authenticated `404` from Order Service is expected until the endpoints are implemented.
- [x] Verify the Jenkins test command includes the module, the SonarQube paths cover its sources and reports, and production Compose references its GHCR image.
- [ ] Confirm the Jenkins build and SonarQube scan on the Phase 2 PR.

## Phase 3 — Shopping cart

### 1. Build the cart API

- [x] Allow signed-in `CLIENT` users to use the cart. Use the verified user ID from Gateway to load and update their own MongoDB cart.

| Endpoint | Behavior |
| --- | --- |
| `GET /cart` | Read the current cart. Return an empty cart if the buyer has none. |
| `POST /cart/items` | Add a product and quantity. Increase the existing quantity if the product is already in the cart. |
| `PATCH /cart/items/{productId}` | Set the product's quantity. |
| `DELETE /cart/items/{productId}` | Remove one product from the cart. |
| `DELETE /cart` | Remove all items from the buyer's cart. Return `204` even if it is already empty. |

### 2. Check stock and calculate totals

- [x] Use Product Service for current product details, prices, and stock. Require positive whole quantities. Reject adds or edits above available stock and report the available quantity.
- [x] Keep deleted, out-of-stock, and over-stock lines visible with a reason. Let buyers remove them or lower the quantity where stock permits. Exclude those lines from checkout and the payable total until resolved.
- [x] Calculate line prices and the cart total on the backend in USD. Persist product IDs and quantities so the cart survives a refresh. Save a quantity change only if the stored items still match the items read by the request.

### 3. Build the Angular cart and checkout handoff

- [x] Add an **Add to cart** action in product details and a protected `/shop/cart` page. Prompt guests to sign in. Show items, quantity controls, removal, totals, and empty and error states.
- [x] Select all purchasable items by default and let buyers uncheck any line. Show the selected total and enable checkout when at least one purchasable item is selected.
- [x] Show the selected items and their total on `/shop/checkout`. Phase 4 adds the address step before review, followed by Pay on Delivery confirmation and order creation.

### 4. Add tests

- [x] Cover cart access, account isolation, persistence after refresh, repeated adds, stock limits, unavailable items, totals, selection, checkout review, and clearing an empty or populated cart.
- [x] Verify the browser audit flow with an isolated cart database and test catalog: add products, change a quantity, refresh `/shop/cart`, and confirm the saved quantity. Uncheck a line and verify the checkout review contains only the selected items.
- [ ] Confirm the Phase 3 PR passes Jenkins and SonarQube.

## Phase 4 — Checkout and Pay on Delivery

### 1. Complete checkout

- [ ] Add the checkout steps in this order: enter a free-text delivery address, review the selected items and USD total, and confirm Pay on Delivery. Require a nonblank address and skip address format or postal validation.
- [ ] Implement `POST /orders` for signed-in buyers. Accept the selected product IDs, reviewed quantities and unit prices, delivery address, and a checkout ID. Verify the selection against the buyer's cart and read current prices and stock from Product Service. Calculate totals on the server.
- [ ] If any reviewed price changes, return the updated quote and require the buyer to confirm it again. If stock or cart contents change, show which lines need attention before checkout can proceed.

### 2. Deduct stock and create seller orders

- [ ] Disable **Confirm Pay on Delivery** while the request is pending and reuse the same checkout ID for a repeat submission. Claim checkout on the buyer's cart with one atomic update before deducting stock. A duplicate request should report that checkout is in progress or return the existing order IDs if it has finished.
- [ ] Add an internal Product Service operation that deducts stock only when enough remains. If a deduction fails definitively, reverse the deductions already made for that checkout.
- [ ] After all deductions succeed, create one `PENDING` order per seller. Add `checkoutId` and `sellerId` to each order and enforce one order per checkout and seller. Save each seller's item snapshots, subtotal as `totalAmount`, and the delivery address.
- [ ] Confirm checkout after all seller orders exist. Clear only the purchased cart lines, preserve unselected and subsequently edited lines, and release the cart's checkout claim when processing ends.

### 3. Define order statuses

- [ ] Give each seller order its own status. Create it as `PENDING` and record the first timeline entry with the status, timestamp, and buyer ID.

| Current status | Next status | Who can act |
| --- | --- | --- |
| `PENDING` | `CONFIRMED` | The order's seller accepts it. |
| `PENDING` | `CANCELLED` | The buyer or the order's seller cancels it. |
| `CONFIRMED` | `SHIPPED` | The order's seller dispatches it. |
| `CONFIRMED` | `CANCELLED` | The order's seller cancels it before dispatch. |
| `SHIPPED` | `DELIVERED` | The order's seller marks it delivered. |

- [ ] Treat `DELIVERED` and `CANCELLED` as final. In the order management phase, enforce the transitions, record each change with its timestamp and actor ID, and restore stock once per cancelled order.

### 4. Show confirmation and test

- [ ] Show a single checkout confirmation with all seller order IDs and the combined total.
- [ ] Test price reconfirmation, insufficient stock, partial stock reversal, the initial status and timeline entry, and multi-seller checkout with unselected items left in the cart. Submit the same checkout twice concurrently and verify that stock is deducted once and only one order per seller is created.

## Phase 5 — Order history and management

### 1. List and view orders

- [ ] Add `GET /orders` with pagination, newest first, and filters for status, order date range, and exact order ID. Buyers see their purchases and sellers see orders assigned to them.
- [ ] Add `GET /orders/{orderId}` with item snapshots, USD total, delivery address, and status timeline. Verify buyer or seller ownership on list, detail, and action requests.

### 2. Add order actions

- [ ] Add `PATCH /orders/{orderId}/status` and enforce the Phase 4 transition table. Update the status and record the timeline entry together. On cancellation, restore stock through Product Service once per order item, even if the request is repeated.
- [ ] Add `DELETE /orders/{orderId}` to hide a `DELIVERED` or `CANCELLED` order from the buyer's history. Keep the order record available to the seller and for analytics.
- [ ] Add `POST /orders/{orderId}/redo` for the buyer. Check all original quantities against current stock, including quantities already in the cart. Add all items in one cart update if they pass. If any item fails, keep the cart intact and report which items blocked the redo. Show current prices in the cart.

### 3. Update Angular and add tests

- [ ] Build buyer and seller order lists and details. Match the API filters and show the appropriate actions, status timeline, and action errors.
- [ ] Test order visibility, search and pagination, allowed and rejected transitions, stock restoration on repeated cancellation, history removal, and redo with both available and unavailable items.

## Phase 6 — Buyer and seller profile analytics

### 1. Add analytics to Order Service

- [ ] Add authenticated `GET /orders/analytics`. Use the signed-in account's role and ID to aggregate its own orders in MongoDB.
- [ ] Calculate all-time metrics from `DELIVERED` orders. Treat delivery as payment collected for Pay on Delivery. Include delivered orders hidden from the buyer's history.
- [ ] For buyers, return total spent in USD and three top 5 rankings: most-bought products by units, products with the most spend, and categories by units bought.
- [ ] For sellers, return revenue in USD, units sold, and the top 5 products by units sold.
- [ ] Group by the product and category IDs saved at checkout. Use the name from the latest delivered order item for each product label and group items without a category under **Uncategorized**. Break ranking ties by ID.

### 2. Update Angular and add tests

- [ ] Add totals and charts to the buyer profile and seller dashboard. Show clear loading, empty, and error states.
- [ ] Test totals and rankings across buyers, sellers, and order statuses. Cover hidden orders, uncategorized items, and products renamed or deleted after checkout.
