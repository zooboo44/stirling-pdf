# Stirling-PDF Developer Guide

## 1. Introduction

Stirling-PDF is a robust, locally hosted, web-based PDF manipulation tool. **Stirling 2.0** represents a complete frontend rewrite with a modern React SPA (Single Page Application).

This guide focuses on developing for Stirling 2.0, including both the React frontend and Spring Boot backend development workflows.

## 2. Project Overview

**Stirling 2.0** is built using:

**Backend:**
- Spring Boot (requires JDK 25)
- PDFBox for core PDF operations
- Stirling Office Convert (in-process Java library) for document conversions
- qpdf for PDF optimization
- Spring Security, for accounts and sign-in (`security.enableLogin`)
- Lombok for reducing boilerplate code

**Frontend (React SPA):**
- React + TypeScript
- Vite for build tooling and development server
- Mantine UI component library
- TailwindCSS for styling
- PDF.js for client-side PDF rendering
- PDF-LIB.js for client-side PDF manipulation
- IndexedDB for client-side file storage and thumbnails
- i18next for internationalization

**Infrastructure:**
- Docker for containerization
- Gradle for build management

## 3. Development Environment Setup

### Prerequisites

- [Task](https://taskfile.dev/installation/) (optional; wraps the Gradle and npm commands)
- Docker
- Git
- Java JDK 25
- Node.js 22+ and npm (required for frontend development)
- Gradle 9.0 or later (Included within the repo)

### Optional System Dependencies

These are not required to run the app but enable specific features. The app detects them at startup and disables the relevant features if they are missing.

| Dependency | Feature | Install |
|---|---|---|
| Tesseract | OCR | `brew install tesseract` / `apt install tesseract-ocr` |
| qpdf | PDF optimisation | `brew install qpdf` / `apt install qpdf` |

### Setup Steps

1. Clone the repository:

   ```bash
   git clone https://github.com/zooboo44/stirling-pdf.git
   cd stirling-pdf
   ```

2. Install Docker and JDK 25 if not already installed.

3. Install a recommended Java IDE such as Eclipse, IntelliJ, or VSCode
   1. Only VSCode
      1. Open VS Code.
      2. When prompted, install the recommended extensions.
      3. Alternatively, open the command palette (`Ctrl + Shift + P` or `Cmd + Shift + P` on macOS) and run:

        ```sh
        Extensions: Show Recommended Extensions
        ```

      4. Install the required extensions from the list.

4. Lombok Setup
Stirling-PDF uses Lombok to reduce boilerplate code. Some IDEs, like Eclipse, don't support Lombok out of the box. To set up Lombok in your development environment:
Visit the [Lombok website](https://projectlombok.org/setup/) for installation instructions specific to your IDE.

5. **Frontend Setup (Required for Stirling 2.0)**
   Navigate to the frontend directory and install dependencies using npm.

### Verify Setup

Run `npm ci` in `frontend/`; Gradle fetches its own dependencies. Then run the checks listed in [AGENTS.md](../../AGENTS.md#commands).

## 4. Stirling 2.0 Development Workflow

### Frontend Development (React)
The frontend is a React SPA that runs independently during development:

1. **Start the backend**: `./gradlew :stirling-pdf:bootRun` (serves API endpoints on localhost:8080)
2. **Start the frontend dev server**: `npm run dev` in `frontend/` (serves UI on localhost:5173)
3. **Development flow**: The Vite dev server automatically proxies API calls to the backend

### File Storage Architecture
Stirling 2.0 uses client-side file storage:
- **IndexedDB**: Stores files locally in the browser with automatic thumbnail generation
- **PDF.js**: Handles client-side PDF rendering and processing
- **URL Parameters**: Support for deep linking and tool state persistence

## 5. Project Structure

```
app/common/      Shared services, configuration and models
app/core/        The application: controllers, PDF processing, bundled web app
app/accounts/    Accounts, sign-in, API keys, SSO, audit log, shared spaces
frontend/        React web app (src/editor/core)
docker/          Dockerfiles and compose files
docs/            Documentation
scripts/         Container start-up and maintenance scripts
testing/         Integration tests
```

## 6. Docker-based Development

Stirling-PDF offers several Docker versions:

- Full: All features included
- Ultra-Lite: Basic PDF operations only
- Fat: Includes additional libraries and fonts predownloaded

### Compose files

`docker/compose/` has one compose file per image. From the repo root:

```bash
docker compose -f docker/compose/docker-compose.yml up --build
```

## 7. Testing

Unit tests:

```bash
./gradlew test --parallel --continue
cd frontend && npm test
```

Integration tests build the Docker images, start each one, and run the Cucumber suite against the full image:

```bash
testing/test.sh
```

The Cucumber suite also runs against a server you started yourself. If sign-in is on, start the server with an administrator the tests can use (`SECURITY_INITIALLOGIN_USERNAME` and `SECURITY_INITIALLOGIN_PASSWORD`), and pass the same values as `TEST_ADMIN_USERNAME` and `TEST_ADMIN_PASSWORD`:

```bash
cd testing/cucumber
pip install -r requirements.txt
BASE_URL=http://localhost:8080 python -m behave
```

Tests of OCR, compression and similar tools need the external programs those tools call, which the Docker image includes.

## 8. Contributing

See [CONTRIBUTING.md](../../.github/CONTRIBUTING.md).

## 9. API Documentation

API documentation is available at `/swagger-ui/index.html` when running the application.

## 10. Customization

Stirling-PDF can be customized through environment variables or a `settings.yml` file. Key customization options include:

- Application name and branding
- Security settings
- UI customization
- Endpoint management

When using Docker, pass environment variables using the `-e` flag or in your `docker-compose.yml` file.

Example:

```bash
docker run -p 8080:8080 -e UI_APPNAMENAVBAR="My PDF Tool" <your image>
```

`app/core/src/main/resources/settings.yml.template` lists every setting. Each can be given as an environment variable named after its path, so `ui.appNameNavbar` becomes `UI_APPNAMENAVBAR`.

## 11. Language Translations

The web app's texts are in `frontend/public/locales/<language>/translation.toml`. Add or change the
English text in `en-US` first; the app falls back to it for keys that another language lacks.
`scripts/translations/README.md` describes the helpers that find, translate and check missing keys.

Messages that the server writes itself are in `app/core/src/main/resources/messages.properties`.

## Code examples

### Adding a tool to the web app

See [ADDING_TOOLS.md](ADDING_TOOLS.md).

### Adding a New Feature to the Backend (API)

1. **Create a New Controller:**
   - Create a new Java class in the `app/core/src/main/java/stirling/software/SPDF/controller/api` directory.
   - Annotate the class with `@RestController` and `@RequestMapping` to define the API endpoint.
   - Ensure to add API documentation annotations like `@Tag(name = "General", description = "General APIs")` and `@Operation(summary = "Crops a PDF document", description = "This operation takes an input PDF file and crops it according to the given coordinates.")`.
   - If the endpoint transforms a document, declare what it accepts and produces with `@ToolIO`, for example `@ToolIO(produces = ToolFormat.PDF)`. This is what lets a pipeline containing the step be checked before it runs, so a chain that cannot work is caught in the builder rather than part-way through a job. Endpoints under the tool namespaces are required to carry it - `ToolIODeclarationCoverageTest` fails the build otherwise. See [Declaring tool inputs and outputs](#declaring-tool-inputs-and-outputs).

   ```java
   package stirling.software.SPDF.controller.api;

   import org.springframework.web.bind.annotation.GetMapping;
   import org.springframework.web.bind.annotation.RequestMapping;
   import org.springframework.web.bind.annotation.RestController;
   import io.swagger.v3.oas.annotations.Operation;
   import io.swagger.v3.oas.annotations.tags.Tag;

   @RestController
   @RequestMapping("/api/v1/new-feature")
   @Tag(name = "General", description = "General APIs")
   public class NewFeatureController {

       @GetMapping
       @Operation(summary = "New Feature", description = "This is a new feature endpoint.")
       public String newFeature() {
           return "NewFeatureResponse";
       }
   }
   ```

2. **Define the Service Layer:** (Not required but often useful)
   - Create a new service class in the `app/core/src/main/java/stirling/software/SPDF/service` directory.
   - Implement the business logic for the new feature.

   ```java
   package stirling.software.SPDF.service;

   import org.springframework.stereotype.Service;

   @Service
   public class NewFeatureService {

       public String getNewFeatureData() {
           // Implement business logic here
           return "New Feature Data";
       }
   }
   ```

2b. **Integrate the Service with the Controller:**

- Autowire the service class in the controller and use it to handle the API request.

  ```java
  package stirling.software.SPDF.controller.api;

  import org.springframework.beans.factory.annotation.Autowired;
  import org.springframework.web.bind.annotation.GetMapping;
  import org.springframework.web.bind.annotation.RequestMapping;
  import org.springframework.web.bind.annotation.RestController;
  import stirling.software.SPDF.service.NewFeatureService;
  import io.swagger.v3.oas.annotations.Operation;
  import io.swagger.v3.oas.annotations.tags.Tag;

  @RestController
  @RequestMapping("/api/v1/new-feature")
  @Tag(name = "General", description = "General APIs")
  public class NewFeatureController {

      @Autowired
      private NewFeatureService newFeatureService;

      @GetMapping
      @Operation(summary = "New Feature", description = "This is a new feature endpoint.")
      public String newFeature() {
          return newFeatureService.getNewFeatureData();
      }
  }
  ```

### Declaring tool inputs and outputs

An endpoint that transforms a document declares what it accepts and produces with `@ToolIO`. This is the single source of truth: it is published into the OpenAPI spec as an `x-stirling-io` extension, and generated from there into the frontend (`toolIO.ts`). A pipeline can therefore be checked while it is being edited, instead of failing part-way through a job.

```java
@ToolIO(produces = ToolFormat.PDF)
```

`accepts` defaults to `{ ToolFormat.PDF }` and `arity` to `ToolArity.SISO`, so most tools only declare what they produce.

- **`ToolFormat`** is the kind of file: `PDF`, `PDF_ENCRYPTED`, `IMAGE`, `ZIP`, `WORD`, `PPT`, `EXCEL`, `CSV`, `HTML`, `XML`, `JSON`, `TEXT`, `MARKDOWN`, `JAVASCRIPT`, `EBOOK`, `EMAIL`, `POSTSCRIPT`, `VIDEO`, `CBZ`, `CBR`, plus `ANY` (accepts or produces anything) and `NONE` (returns a report, not a file). Encryption is a format rather than a flag, so the default `accepts = PDF` means an endpoint rejects an encrypted PDF unless it opts in.
- **`ToolArity`** is how many files go in and out: `SISO`, `SIMO`, `MISO`, `MIMO`. This axis carries ZIP-as-transport. A splitter is `produces = PDF, arity = SIMO`, and the caller unpacks the archive; an endpoint whose deliverable really is an archive declares `produces = ZIP` with a single-output arity and stays packed.

When the output depends on a parameter, declare the exception as a case rather than picking one answer. Add Password produces an encrypted PDF unless both passwords are blank, in which case it has only set permissions:

```java
@ToolIO(
        produces = ToolFormat.PDF_ENCRYPTED,
        cases =
                @ToolIOCase(
                        when = {
                            @ToolIOWhen(param = "password", matches = ""),
                            @ToolIOWhen(param = "ownerPassword", matches = "")
                        },
                        produces = ToolFormat.PDF,
                        arity = ToolArity.SISO))
```

Every condition in a `when` must hold for the case to apply, and `matches` is compared as a string, case-insensitively, with an empty string matching an absent or blank value. If a case reads a parameter that is not set yet, the output is reported as uncertain and the chain warns rather than erroring.

Endpoints under the tool namespaces must carry a declaration; `ToolIODeclarationCoverageTest` fails the build for any that does not, with a short allowlist for endpoints that manage a session, a device or a stored resource rather than transforming a document. The matching rules are implemented three times (Java `ToolChainValidator`, `toolIOCompat.ts`, `tool_io_compat.py`) and pinned to the same answers by the shared fixtures in `testing/tool-io-cases.json`, so a behaviour change belongs in that file first.
