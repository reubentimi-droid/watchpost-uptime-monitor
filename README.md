# Watchpost

An uptime monitor with an AI assistant. Sign in, add websites, servers or devices, and Watchpost checks them on a schedule, records every outage, and lets you ask Gemini what is going on.

Built from [spring-gemini-example](https://github.com/jravi123/spring-gemini-example): Spring Boot, Spring AI with Vertex AI Gemini, Cloud Datastore, plain HTML and JavaScript, deployed to Cloud Run.

## Run it in Google Cloud Shell

From the project folder:

```bash
chmod +x run.sh mvnw

# 1. Pick your project by number and enable the APIs
./run.sh --apis-only

# 2. Start the app
./mvnw spring-boot:run
```

Click **Web Preview**, then **Preview on port 8080**.

## Deploy it

```bash
./run.sh
```

This tests, builds and deploys to Cloud Run, prints the public URL, and creates a Cloud Scheduler job that runs the uptime checks every minute. If the tests or the SpotBugs scan get in the way: `./run.sh --skip-tests --skip-scans`.

**When the class is over**, stop the every-minute job so it does not keep running:

```bash
gcloud scheduler jobs delete watchpost-run-checks --location=us-central1
```

## Where each rubric item lives

| Requirement | Where |
|---|---|
| Login screen | `login.html`, `AccountController.login`, `AccountService.authenticate` |
| Not signed in, so redirect to login | `AuthFilter` guards every page and API call |
| Profile page saved to Datastore | `signup.html`, `AccountService.register`, the `User` entity. `profile.html` reads it back and edits it |
| New service with its own HTML page | `monitors.html` |
| New service saves and retrieves Datastore data | `MonitorService` with the `Monitor` and `Incident` entities; `Report` for AI reports |
| Vertex AI endpoint | `BackendService.chat` and `BackendService.generateReport`, called through `AiController` |

## How it works

**Checks.** `MonitorScheduler` (on your computer) or Cloud Scheduler (on Cloud Run) calls `MonitorService.runDueChecks`. `UptimeChecker` does the network work. There are three kinds:

- **HTTP** loads a web address. Any status below 400 counts as up.
- **TCP** opens a port, such as `1.1.1.1:53`.
- **Heartbeat** is for devices on a private network, which the cloud cannot reach. The device calls a secret link with `curl`, and is marked down if it stops.

A failed check is tried again two seconds later before it counts, so one blip is not an outage.

**Uptime %** is successful checks divided by all checks, over up to 90 days.

**AI.** Every chat message goes to Gemini with a fresh summary of the user's devices and incidents (`MonitorService.describeForAi`), so answers come from real data.

**Security.** Passwords are stored as salted PBKDF2 hashes. The session cookie is HttpOnly and only its hash is stored. Private addresses are refused, so nobody can use the app to probe Google Cloud's internal services.

## Datastore kinds

| Kind | Holds |
|---|---|
| `User` | First name, last name, email, username, password hash |
| `Session` | Who is signed in |
| `Monitor` | Each device and its check history |
| `Incident` | Each outage: cause, start, end |
| `Report` | Saved AI reports |
