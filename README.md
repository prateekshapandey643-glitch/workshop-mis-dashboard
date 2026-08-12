## 📐 Project Architecture

```mermaid
flowchart LR

    A[📂 Excel Files]
    B[⚙️ Import Service]
    C[(🗄️ MySQL Database)]
    D[🚀 Dashboard APIs]
    E[💻 Frontend Dashboard]

    A -->|Read Excel| B
    B -->|Validate & Process| C
    C -->|Fetch Data| D
    D -->|JSON Response| E
```
# Workshop MIS & Analytics Dashboard System

A Spring Boot backend system that imports Excel-based workshop service data, links records across multiple sources using the Job Card (JC) Number, and exposes REST APIs for an interactive management dashboard.

---

## Tech Stack

| Layer | Technology |
|---|---|
| Language | Java 21 |
| Framework | Spring Boot 4.0.7 |
| ORM | Hibernate / Spring Data JPA |
| Database | MySQL 8.0 |
| Excel Handling | Apache POI |
| Build Tool | Maven |
| Frontend | Plain HTML + JS (served via Spring Boot static resources) |

---

## Project Structure

```
workshop-mis-dashboard/
├── src/main/java/com/invenlogic/workshopmis/
│   ├── entity/          → JobCard, ServiceAdvisor, WarrantyClaim, InvoiceCancel, SpareConsumption
│   ├── repository/      → JPA repositories for each entity
│   ├── service/         → Excel import services, Excel export service, MIS linking service
│   ├── controller/      → REST controllers (upload, dashboard, MIS report, export)
│   └── dto/             → MISReportDTO (combined cross-table response)
├── src/main/resources/
│   ├── application.properties
│   └── static/index.html   → Frontend dashboard UI
└── pom.xml
```

---

## Database Setup

1. Create a MySQL database:
   ```sql
   CREATE DATABASE workshop_mis;
   ```
2. Update `src/main/resources/application.properties` with your MySQL credentials:
   ```properties
   spring.datasource.url=jdbc:mysql://localhost:3306/workshop_mis
   spring.datasource.username=root
   spring.datasource.password=yourpassword
   spring.jpa.hibernate.ddl-auto=update
   server.port=8081
   ```
3. Tables (`job_card`, `service_advisor`, `warranty_claim`, `invoice_cancel`, `spare_consumption`) are auto-created by Hibernate on first run.

---

## Running the Application

1. Import the project into Eclipse/IntelliJ as a Maven project.
2. Run `WorkshopMisDashboardApplication.java` as a Spring Boot App.
3. Application starts on: `http://localhost:8081`
4. Dashboard UI available at: `http://localhost:8081/`

---

## Data Linking Logic

All records are linked using **JC Number** as the common key (case-insensitive matching):

| Source | Linked To | Key |
|---|---|---|
| Spare Consumption | Job Card | JC Number |
| Warranty Claim | Job Card | JC Number |
| Invoice Cancel | Job Card | JC Number / Invoice Number |
| Service Advisor | Job Card | Service Advisor ID |

The `MISReportService` combines data from all five tables into a single unified response per Job Card.

---

## API Endpoints

### Excel Upload
| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/upload/jobcard` | Import Job Card Excel |
| POST | `/api/upload/service-advisor` | Import Service Advisor Excel |
| POST | `/api/upload/warranty` | Import Warranty Claim Excel |
| POST | `/api/upload/spare` | Import Spare Consumption Excel |
| POST | `/api/upload/invoice-cancel` | Import Invoice Cancel Excel |

Upload as `multipart/form-data` with key `file`.

### MIS Linked Report
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/mis/{jcNumber}` | Combined record across all 5 tables for one Job Card |

### Dashboards
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/dashboard/job-summary` | Total / Open / Closed / Cancelled Job Cards. Supports `?branch=` and `?status=` filters |
| GET | `/api/dashboard/revenue-summary` | Total Labour / Spare / Invoice amounts |
| GET | `/api/dashboard/advisor-performance` | Job Card count grouped by Service Advisor |
| GET | `/api/dashboard/branch-performance` | Job Card count grouped by Branch |
| GET | `/api/dashboard/warranty-summary` | Warranty claim counts by status + amounts |
| GET | `/api/dashboard/invoice-cancel-summary` | Cancelled invoice totals, by branch/advisor/reason |
| GET | `/api/dashboard/amc-summary` | AMC job card and claim counts + amounts |
| GET | `/api/dashboard/pending-amount-summary` | Pending Warranty / Invoice / Labour / Spare amounts |

### Excel Export
| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/export/jobcards` | Download Job Cards as `.xlsx` |
| GET | `/api/export/service-advisors` | Download Service Advisors as `.xlsx` |
| GET | `/api/export/warranty-claims` | Download Warranty Claims as `.xlsx` |
| GET | `/api/export/invoice-cancel` | Download Invoice Cancel data as `.xlsx` |
| GET | `/api/export/spare-consumption` | Download Spare Consumption data as `.xlsx` |

---

## Sample Test (curl)

```bash
curl http://localhost:8081/api/dashboard/job-summary
curl "http://localhost:8081/api/dashboard/job-summary?branch=Pune"
curl http://localhost:8081/api/mis/JC001
```

---

## Features Implemented

- [x] Excel file upload for all 5 source types
- [x] Automated data linking via JC Number (case-insensitive)
- [x] MIS linked report (single JC → cross-table combined view)
- [x] 8 dashboard REST APIs matching assignment spec
- [x] Filters (branch, status) on Job Card Summary
- [x] Excel export for all 5 data tables
- [x] Simple web dashboard UI (cards, tables, filter bar, export buttons)

## Possible Future Enhancements

- Additional filters (date range, service advisor, service type) across all dashboards
- Drill-down detail views from dashboard KPIs to underlying record lists
- Validation and highlighting of incomplete records (e.g., blank Delay Reason) during import
- Auto-refresh dashboards after new Excel uploads
- Authentication/role-based access for branch managers vs admins

---
---

# Dashboard Modules

The application provides multiple dashboard modules for workshop performance analysis.

| Dashboard | Description |
|-----------|-------------|
| Job Card Summary | Displays Total, Open, Closed and Cancelled Job Cards with Branch/Status filters |
| Open Job Cards | Breakdown of open job cards by Service Type (AMC, Warranty, Paid, Running Repair) |
| Closed Job Cards | Breakdown of closed job cards by Service Type |
| Revenue Summary | Total Labour, Spare and Invoice Amount |
| Branch Performance | Total Job Cards grouped by Branch |
| Advisor Performance | Total Job Cards grouped by Service Advisor |
| Warranty Analysis | Claim Status Summary and Claim Amount Analysis |
| AMC Analysis | AMC Job Cards, Claims and Settlement Amount |
| Pending Amount Analysis | Pending Warranty, Labour, Spare and Invoice Amount |
| Invoice Cancellation | Cancelled Invoice Summary by Branch, Advisor and Reason |

---

# Sample API Responses

### Job Summary

```json
{
  "totalJobCards": 21,
  "openJobCards": 4,
  "closedJobCards": 2,
  "cancelledJobCards": 15
}
```

### Revenue Summary

```json
{
  "totalLabourAmount": 152000,
  "totalSpareAmount": 96500,
  "totalInvoiceAmount": 248500
}
```

### Branch Performance

```json
[
  {
    "branch": "Pune",
    "totalJobCards": 4
  },
  {
    "branch": "Mumbai",
    "totalJobCards": 1
  }
]
```

---

# Dashboard Workflow

```mermaid
flowchart TD

A[Upload Excel Files]
B[Excel Import Service]
C[Store Data in MySQL]
D[Generate Dashboard Reports]
E[REST APIs]
F[Dashboard UI]

A --> B
B --> C
C --> D
D --> E
E --> F
```

---

# Application Screens

- Dashboard Home
- Job Card Summary
- Revenue Dashboard
- Warranty Dashboard
- Invoice Cancel Dashboard
- MIS Linked Report
- Excel Upload Screen

> Add screenshots inside a `screenshots/` folder and reference them here.

Example:

```md
## Dashboard

![Dashboard](screenshots/dashboard.png)

## Revenue Summary

![Revenue](screenshots/revenue.png)
```

---

# Deployment

Build Project

```bash
mvn clean install
```

Run

```bash
mvn spring-boot:run
```

Generated JAR

```bash
java -jar target/workshop-mis-dashboard.jar
```

---

# Future Scope

- JWT Authentication
- Role Based Access Control
- Date Range Filters
- Interactive Charts
- Email Reports
- Scheduled Excel Import
- Export Dashboard as PDF
- Cloud Deployment (AWS / Azure)
- Docker Container Support

---

# License

This project is developed for educational and assessment purposes.

---

# Author

**Name:** prateeksha pandey

**Project:** Workshop MIS & Analytics Dashboard System

**Technology:** Spring Boot • Java • MySQL • Apache POI • REST API

**Year:** 2026


