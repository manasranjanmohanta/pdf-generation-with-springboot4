# PDF Generation with Spring-Boot4

A REST API that runs SQL queries against an H2 database and turns the results into styled PDF reports. A report can contain multiple sections, each with its own heading, subtitle, and query. Table columns are derived from the query result, and tables can span pages with repeated column headers and page numbering.

## Requirements

- Java 21
- Apache Maven 3.6.3 or later

## Dependencies

Maven downloads the application dependencies declared in `pom.xml`:

- **Spring Boot 4.2.0** — application framework and dependency management
- **Spring Boot Web** — REST API
- **Spring Boot JDBC** — JDBC access to SQL query results
- **H2 2.4.240** — in-memory database, initialized with sample employee and project data
- **iText 5.5.13.2** — PDF generation and layout
- **Gson 2.10.1** — dynamic mapping of query rows
- **Spring Boot Test** — test dependencies

You do not need to install H2 separately. Maven resolves these libraries during the build.

## Run locally

1. Clone or download this project and open a terminal in the project directory.
2. Check your Java and Maven installations:

   ```bash
   java -version
   mvn -version
   ```

   Ensure Maven is using Java 21.

3. Start the application:

   ```bash
   mvn spring-boot:run
   ```

   The API starts at `http://localhost:8085`. The H2 in-memory database and its sample data are initialized on startup.

To build an executable JAR and run it instead:

```bash
mvn package
java -jar target/springboot-pdf-table-exporter-1.0.0.jar
```

Stop the application with `Ctrl+C`.

## API endpoints

All POST endpoints accept a JSON report request with one or more sections. Each section's `query` must be a valid SQL query for the configured H2 database. The sample schema includes `employees` and `projects`.

### Save a PDF to the server's filesystem

`POST http://localhost:8085/api/pdf/save`

```bash
curl -X POST http://localhost:8085/api/pdf/save \
  -H 'Content-Type: application/json' \
  -d '{
    "documentTitle": "Employee Report",
    "outputFilePath": "exports/employees.pdf",
    "sections": [
      {
        "heading": "Employees",
        "subtitle": "Current employee records",
        "query": "SELECT id, first_name, last_name, department, role FROM employees",
        "startOnNewPage": false
      }
    ]
  }'
```

The response includes the absolute saved path, file size, and page count. The path is on the machine running the application. A relative path is resolved from the application's working directory. If `outputFilePath` is omitted or blank, the PDF is saved under `exports/` in the working directory with a timestamped filename. Reusing a specified path overwrites that file.

### Return a PDF as Base64

`POST http://localhost:8085/api/pdf/base64`

Send the same JSON request shape. The JSON response contains the Base64 PDF and metadata such as filename, byte size, and page count.

### Download or preview a PDF

`POST http://localhost:8085/api/pdf/download`

Send the same JSON request shape. The response body is a PDF. Set `inline` to `true` to request browser display or `false` for an attachment download.

There is also a convenience GET endpoint for quick browser testing:

```text
http://localhost:8085/api/pdf/download?heading=Employees&query=SELECT%20*%20FROM%20employees&inline=true
```

URL-encode SQL and other query parameter values as needed.

## Request fields

- `documentTitle` (string): document title used to name the PDF in Base64 and download responses.
- `sections` (array, required): one or more report sections.
  - `heading` (string): section heading.
  - `subtitle` (string): optional subtitle. If omitted, the result row count is shown.
  - `query` (string, required): SQL query to run.
  - `startOnNewPage` (boolean): start this section on a new page when possible. The first section always starts on the first page.
- `outputFilePath` (string): save destination used by `/api/pdf/save`.
- `inline` (boolean): inline or attachment disposition used by `/api/pdf/download`.

Example with two sections:

```json
{
  "documentTitle": "Company Report",
  "outputFilePath": "exports/company-report.pdf",
  "inline": true,
  "sections": [
    {
      "heading": "Employees",
      "subtitle": "Employee directory",
      "query": "SELECT * FROM employees",
      "startOnNewPage": false
    },
    {
      "heading": "Projects",
      "subtitle": "Project portfolio",
      "query": "SELECT * FROM projects",
      "startOnNewPage": true
    }
  ]
}
```

## H2 console

While the application is running, open `http://localhost:8085/h2-console` and connect with:

- JDBC URL: `jdbc:h2:mem:employeedb`
- User name: `sa`
- Password: leave blank

The database is in memory, so it is recreated and initialized from `schema.sql` and `data.sql` whenever the application starts.
