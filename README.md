# Employee Management System

A full-stack web application for managing employees and their leave requests. The backend is written in plain Java, the frontend in HTML, CSS and JavaScript, and it needs nothing except a JDK to run.

![Dashboard](screenshots/dashboard.png)

![Employee list](screenshots/employees.png)

## Features

- Dashboard with employee counts, pending leave, people on leave today and a department breakdown
- Add, view, edit and delete employees
- Search by name, email or job title, and filter by department and status
- Leave requests with approve and reject actions
- Validation on every field, with messages shown beside the field
- Data saved to a local JSON file, so it is still there after a restart
- Layout that works on desktop and phone, with light and dark colours

## Technology

| Layer | Used |
|---|---|
| Backend | Java 17 or newer, JDK built-in HTTP server |
| API | REST with JSON |
| Frontend | HTML, CSS, JavaScript (no framework) |
| Storage | JSON file |
| Tests | Self-contained Java test runner |

No external libraries are used.

## Run it

1. Install a JDK, version 17 or newer. Check with `java -version`.
2. Download or clone this repository and open a terminal in the project folder.
3. Start the application:

```bash
java Build.java run
```

4. Open <http://localhost:8080>. Press `Ctrl+C` in the terminal to stop.

To use another port: `java Build.java run 9090`

The first start adds four fictional employees and one leave request. Data is saved in `data/ems-data.json`. Delete that file while the application is stopped to start again.

## Test it

```bash
java Build.java test
```

## Online demo

GitHub Pages cannot run Java. When the pages in `docs/` are opened on GitHub Pages, they switch to a **demo mode** written in JavaScript that follows the same rules and keeps data in the visitor's browser.

To publish it: **Settings → Pages → Deploy from a branch → `main` → `/docs` → Save**.

## Business rules

- Email addresses are unique, ignoring upper and lower case.
- Salary is a whole number from 0 to 100,000,000.
- The joining date is between 1 January 1970 and one year from today.
- Only active employees can request leave or have it approved.
- A request covers at most 60 calendar days, counting the first and last day.
- A request cannot overlap pending or approved leave of the same employee.
- Only pending requests can be approved or rejected.
- Deleting an employee also deletes their leave requests.

## REST API

| Method | Address | Purpose |
|---|---|---|
| GET | `/api/dashboard` | Summary counts |
| GET | `/api/employees?q=&department=&status=` | List and search employees |
| POST | `/api/employees` | Add an employee |
| GET | `/api/employees/{id}` | View an employee |
| PUT | `/api/employees/{id}` | Replace an employee's details |
| DELETE | `/api/employees/{id}` | Delete an employee |
| GET | `/api/leaves?status=` | List leave requests |
| POST | `/api/leaves` | Create a leave request |
| PATCH | `/api/leaves/{id}` | Approve or reject, with `{"status":"APPROVED"}` or `{"status":"REJECTED"}` |

Departments: `ENGINEERING`, `HR`, `FINANCE`, `SALES`, `OPERATIONS`. Employee status: `ACTIVE`, `INACTIVE`. Leave type: `CASUAL`, `SICK`, `EARNED`.

Example body for adding an employee:

```json
{
  "firstName": "Asha",
  "lastName": "Sample",
  "email": "asha@example.com",
  "department": "ENGINEERING",
  "jobTitle": "Software Engineer",
  "salary": 700000,
  "joiningDate": "2025-06-01",
  "status": "ACTIVE"
}
```

A leave request uses `employeeId`, `type`, `startDate`, `endDate` and `reason`.

## Project structure

```
Build.java                      builds, runs and tests the project
src/main/java/com/aadesh/ems/
  App.java                      entry point
  web/                          HTTP server, REST API, page files
  service/                      business rules and validation
  store/                        saving and loading the JSON file
  model/                        employee and leave types
  json/                         small JSON reader and writer
src/test/java/com/aadesh/ems/   tests
docs/                           web pages
screenshots/                    images used in this README
```

## Limitations

This is a learning and portfolio project, meant to run on your own computer.

- There is no login or user roles. Anyone using the computer can change the data.
- The server accepts connections from the same computer only. Do not expose it to a network without adding authentication and HTTPS.
- A JSON file suits small amounts of data and a single running copy of the application.

## Possible next steps

- Login with administrator and employee roles
- A database such as MySQL or PostgreSQL
- Move the backend to Spring Boot
- Pagination and CSV export
