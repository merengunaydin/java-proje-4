# Campus Food Sharing System: Design Notes

These notes cover the analysis and design material the report asks for: the object model,
the entity/boundary/control classification, the architecture, the threads and the data storage.

## 1. Requirements → implementation

| Requirement | Where it is implemented |
|---|---|
| Cafeteria staff add available food items | `AddFoodPane` → `ADD_FOOD` request → `FoodService.addFood` |
| Specify food quantity and expiration time | Quantity spinner, date + time pickers; validated by `FormValidator` (client) and `FoodService` (server) |
| Students view available food | `AvailableFoodPane` (search, category filter, live updates) |
| Students reserve food items | `RESERVE_FOOD` → `FoodService.reserve` → `FoodItem.reserve` (`Reservable`) |
| Update remaining quantities | Automatic on reserve and cancel; staff can also set it in `ManageFoodPane` (`UPDATE_QUANTITY`) |
| Display total amount of food shared | `StatisticsPane` (KPI cards, pie chart, bar chart), pushed live with `STATS_UPDATED` |
| OOP: `FoodItem`, `User`, `Student`, `CafeteriaStaff`, `Reservable` | `com.campusfood.model` |
| Networking: share food availability between clients | TCP sockets, `FoodServer` broadcasts `ServerEvent`s to every client |
| Multithreading: simultaneous reservation requests | One thread per client; a lock on each item in `FoodService.reserve`; `LoadSimulator` shows the result |
| Persistent storage | SQLite database (`DatabaseManager`), transactions |
| JavaFX, multiple screens | Login, Register, Student dashboard (3 tabs), Staff dashboard (4 tabs) |

## 2. Class diagram (UML)

```mermaid
classDiagram
    direction LR
    class User {
        <<abstract>>
        -int id
        -String username
        -String fullName
        +getRole()* Role
        +canManageFood()* boolean
        +canReserveFood()* boolean
        +getDisplayInfo()* String
    }
    class Student {
        -String studentNumber
    }
    class CafeteriaStaff {
        -String cafeteriaName
    }
    class Reservable {
        <<interface>>
        +getAvailableQuantity() int
        +isReservable() boolean
        +reserve(int quantity)
        +release(int quantity)
        +canReserve(int quantity) boolean
    }
    class FoodItem {
        -int id
        -String name
        -FoodCategory category
        -int totalQuantity
        -int availableQuantity
        -LocalDateTime expiresAt
        -FoodStatus status
        +reserve(int) synchronized
        +release(int) synchronized
        +updateAvailableQuantity(int)
        +snapshot() FoodItem
    }
    class Reservation {
        -int id
        -int quantity
        -String pickupCode
        -ReservationStatus status
    }
    class SharingStats {
        -int totalPortionsShared
        -double foodSavedKg
        +getCo2SavedKg() double
    }
    class FoodCategory {
        <<enumeration>>
        MAIN_DISH SOUP SALAD ...
        -double averagePortionKg
    }

    User <|-- Student
    User <|-- CafeteriaStaff
    Reservable <|.. FoodItem
    FoodItem --> FoodCategory
    CafeteriaStaff "1" --> "*" FoodItem : publishes
    Student "1" --> "*" Reservation : makes
    Reservation "*" --> "1" FoodItem : for

    class FoodService {
        -Map~Integer, FoodItem~ foodItems
        +register() User
        +login() User
        +addFood() FoodItem
        +reserve() Reservation
        +cancelReservation() Reservation
        +markCollected() Reservation
        +getStatistics() SharingStats
        +checkExpirations(now) int
    }
    class DatabaseManager
    class FoodServer
    class ClientHandler {
        <<Runnable>>
    }
    class ExpirationMonitor
    class FoodEventListener {
        <<interface>>
        +onEvent(ServerEvent)
    }
    FoodServer "1" o-- "*" ClientHandler
    FoodServer --> ExpirationMonitor
    FoodServer ..|> FoodEventListener : broadcast
    ClientHandler --> FoodService
    ExpirationMonitor --> FoodService
    FoodService --> DatabaseManager
    FoodService --> FoodEventListener : notifies

    class BaseView {
        <<abstract>>
        +createContent()* Parent
        +getTitle()* String
    }
    class DashboardView {
        <<abstract>>
        +createTabs()* List~Tab~
        +onServerEvent(ServerEvent)*
    }
    class Refreshable {
        <<interface>>
        +refresh()
        +tick()
    }
    BaseView <|-- LoginView
    BaseView <|-- RegisterView
    BaseView <|-- DashboardView
    DashboardView <|-- StudentDashboard
    DashboardView <|-- StaffDashboard
    Refreshable <|.. AvailableFoodPane
    Refreshable <|.. MyReservationsPane
    Refreshable <|.. ManageFoodPane
    Refreshable <|.. StaffReservationsPane
    Refreshable <|.. StatisticsPane
    DashboardView --> FoodClient
    FoodClient --> ServerConnection
```

(The diagram is in Mermaid format. GitHub and VS Code draw it automatically, and
https://mermaid.live can export it as PNG/SVG for the report.)

## 3. Entity, boundary and control objects

| Type | Classes |
|---|---|
| **Entity** (data of the domain) | `User`, `Student`, `CafeteriaStaff`, `FoodItem`, `Reservation`, `SharingStats`, enums `FoodCategory`, `FoodStatus`, `ReservationStatus`, `Role` |
| **Boundary** (interaction with users and other systems) | JavaFX screens: `LoginView`, `RegisterView`, `StudentDashboard`, `StaffDashboard`, `AvailableFoodPane`, `MyReservationsPane`, `AddFoodPane`, `ManageFoodPane`, `StaffReservationsPane`, `StatisticsPane`; network boundary: `ServerConnection`, `FoodClient`, `ClientHandler`; storage boundary: `DatabaseManager` |
| **Control** (use case logic) | `FoodService`, `FoodServer`, `ExpirationMonitor`, `CampusFoodApp` (screen navigation), `FormValidator` |

## 4. Architecture

A **client-server architecture** split into **layers**:

```
 JavaFX client (many)                         Server (one)
 ┌─────────────────────────┐   TCP socket   ┌──────────────────────────────┐
 │ Views (boundary)        │  Request  ───▶ │ FoodServer / ClientHandler   │
 │ FoodClient (typed API)  │  ◀─── Response │ FoodService (business logic) │
 │ ServerConnection        │  ◀─── Event    │ DatabaseManager (JDBC)       │
 └─────────────────────────┘                │ SQLite file campusfood.db    │
                                            └──────────────────────────────┘
```

* **Protocol:** Java object serialization. A `Request` has an id, a `RequestType` and named parameters. Each request gets exactly one `Response` with the same id. A `ServerEvent` is pushed without a request (`FOOD_ADDED`, `FOOD_UPDATED`, `RESERVATIONS_CHANGED`, `STATS_UPDATED`, `NOTIFICATION`).
* **Safe deserialization:** both sides set an `ObjectInputFilter` (`NetworkConfig`): only the project's own classes and the JDK types they contain are accepted, with limits on nesting depth and array length. The server also limits the size of a single request (`MessageSizeLimiter`, 256 KB), so a client cannot make the server reserve large amounts of memory.
* **Shared code:** the `model`, `network` and `exception` packages are used by both the client and the server.
* **Access control:** the server keeps the logged-in user per connection. Each request type declares whether it needs a login. `FoodService` checks roles polymorphically (`canManageFood()`, `canReserveFood()`). Staff can only manage the items of their own cafeteria. Cafeteria names are compared without regard to case, and at registration a name is matched to the existing spelling ("main cafeteria" joins "Main Cafeteria"). Creating a staff account needs a registration code. Passwords are stored as salted SHA-256 hashes.

## 5. Threads

| Thread | Where | Job |
|---|---|---|
| `accept-thread` | `FoodServer` | waits for new connections |
| `client-N-reader` | `ClientHandler.run` (cached pool) | reads requests from client N and runs them; one per client, so requests of different clients run **in parallel** |
| `client-N-writer` | `ClientHandler.writeLoop` | writes responses and events from a `BlockingQueue` (producer-consumer); a slow client never blocks others |
| `expiration-monitor` | `ExpirationMonitor` (scheduled executor) | every 15 s: marks expired food, sends "expires soon" warnings |
| `server-listener` | client `ServerConnection` | reads responses/events and completes `CompletableFuture`s |
| `client-sender` | client `ServerConnection` | writes requests so the UI thread never blocks |
| `connect-task` | JavaFX `Task` in `CampusFoodApp.connect` | opens the socket in the background |
| JavaFX Application Thread | all views | UI only; results come back via `Platform.runLater` |

**Handling simultaneous reservations.** `FoodItem.reserve` is `synchronized`, so the check "are there enough portions?" and the decrement happen as one atomic step.
`FoodService.reserve` also takes the item's lock while it writes to the database, and the database write is a transaction. If it fails, the in-memory change is undone with `restoreFrom(snapshot)`.
The lock belongs to one item, so reservations of *different* items still run in parallel. Locks are always taken in the same order (item first, then database), so there is no deadlock.
`FoodServiceTest.concurrentReservationsNeverOversell` (60 threads, 25 portions) and the `LoadSimulator` (N socket clients) show this.

## 6. Database

```sql
users        (id PK, username UNIQUE, password_hash, full_name, role, student_number, cafeteria, created_at)
food_items   (id PK, name, description, category, total_quantity, available_quantity,
              cafeteria, staff_id FK→users, created_at, expires_at, status)
reservations (id PK, food_id FK→food_items, student_id FK→users, quantity, reserved_at,
              pickup_code, status)
```

* SQLite is embedded and needs no installation; the database is a single file (`campusfood.db`).
* Inserting a reservation and updating the item's quantity happen in **one transaction**.
* At startup the server loads the food items into memory (a `ConcurrentHashMap`), so reads are fast. Every change is written to the database at once (write-through).
