# <img src="docs/logo.svg" width="32" alt=""> Pagewright

Self-hosted PDF tools: a web app and server for working with PDFs, with accounts for as many people as you like. It is
free, open source and MIT licensed: no licence keys, user limits, usage limits or paid tier.

This is an independent fork of the MIT-licensed part of
[Stirling PDF](https://github.com/Stirling-Tools/Stirling-PDF). The accounts, single sign-on, audit
log and shared spaces were written for this fork; none of Stirling PDF's separately licensed code
is included. It is not affiliated with or endorsed by Stirling PDF Inc.

![The home screen](docs/images/home-light.png)

## What it does

- **PDF tools**: merge, split, rotate, compress, convert, OCR, redact, sign, watermark, edit text
  and more. Documents are processed in the browser or on your own server.
- **Accounts**: administrators and members, with no limit on either
- **Single sign-on**: Google, GitHub, Keycloak or another OpenID Connect provider
- **API**: nearly every tool, with a personal API key for each script
- **Audit log**: sign-ins, account changes and tool use, searchable and exportable as CSV
- **Shared spaces**: folders that a group shares, with viewer, editor and owner roles
- **Automation**: chains of tools saved as one step

## Run it

There are no ready-made downloads or images yet, so both ways build from source.

### Docker

```bash
git clone https://github.com/zooboo44/stirling-pdf.git
cd stirling-pdf
docker compose -f docker/compose/docker-compose.yml up --build -d
docker logs pagewright
```

The image includes the programs that OCR and Office conversion need. [More about Docker](docker/README.md).

### Java

This needs JDK 25 and Node.js 24.

```bash
./gradlew :stirling-pdf:bootJar -PbuildWithFrontend=true
java -jar app/core/build/libs/stirling-pdf-*.jar
```

Tools that rely on another program, such as Tesseract, are switched off until it is installed.

### First start

Open http://localhost:8080. The page asks for a setup code, which the server has written to its log,
and then creates the first administrator. Add everyone else under Settings, People.

To run it without accounts, set `SECURITY_ENABLELOGIN=false`. Anyone who can reach the server can
then use it.

## Documentation

- [Accounts, single sign-on, audit log and spaces](docs/developer/ACCOUNTS.md)
- [Docker](docker/README.md)
- [OCR](docs/developer/HowToUseOCR.md)
- [Developer guide](docs/developer/DeveloperGuide.md)
- [Adding a language](docs/developer/HowToAddNewLanguage.md)

A running server describes its API at `/swagger-ui/index.html`.

## What it does not have

SAML, SCIM, email invitations, AI tools, automatic form-field detection, PDF/UA tagging and a
desktop app.

## Contributing

See [CONTRIBUTING.md](.github/CONTRIBUTING.md). Report security problems as described in
[SECURITY.md](.github/SECURITY.md).

## Licence

[MIT](LICENSE). Stirling PDF's original copyright notice is kept there. The licences of the
libraries it uses are listed in the app.
