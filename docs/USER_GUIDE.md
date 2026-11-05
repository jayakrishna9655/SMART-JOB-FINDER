# SMART JOB FINDER — COMPLETE USER GUIDE

## 1. Introduction

**Smart Job Finder** is your personal automated job assistant. It continuously monitors LinkedIn job-alert emails via Gmail OAuth 2.0, ingests public ATS job boards (Greenhouse and Lever), compares job descriptions with your actual resume using explainable matching rules, and outputs high-match roles (>= 90%) into a local Notepad-compatible text file.

---

## 2. Quick Start

### Step 1: Configure and Start the Application
Copy `.env.example` to `.env` and set `DB_PASSWORD`. Then double-click `start.bat` or run:
```cmd
start.bat
```
The application starts in the background and opens port 8080.

### Step 2: Open the Dashboard
Open your web browser and go to:
[http://localhost:8080/dashboard](http://localhost:8080/dashboard)

### Step 3: Upload Your Resume
1. In the top right corner of the dashboard, click **📄 Upload Resume**.
2. Select your `.pdf` or `.docx` resume file.
3. The application will parse your resume, extract your technical skills, experience years, education, and save it as the active matching profile.

### Step 4: Configure Gmail OAuth (First Run Only)
1. Follow the [Gmail OAuth Setup Guide](GMAIL_OAUTH_SETUP.md) to place your `credentials.json` into `./credentials/credentials.json`.
2. Authorize once with `curl -X POST http://localhost:8080/api/gmail/authorize` and sign in with Google. Scans never open a browser themselves.

### Step 5: Configure LinkedIn Job Alerts
Follow the [LinkedIn Alert Setup Guide](LINKEDIN_ALERT_SETUP.md) to enable daily alert emails to your Gmail inbox.

### How LinkedIn Email Jobs Get Their Description
LinkedIn emails hold only a preview, and the app never opens LinkedIn pages. For each email job it looks for the full description, in this order:

1. A description already saved for the job, including one you pasted.
2. The company's Greenhouse board, if it is listed in `GREENHOUSE_BOARDS`.
3. The company's Lever site, if it is listed in `LEVER_SITES`.

Company careers websites are not read, because the app only uses sources that are meant to be read automatically.

A match needs the same company and exactly the same title. If no source has the job, it is **not scored** and goes to manual review. On the dashboard, click **Add Description**, paste the full description from the job's page, and add the posting date if the page shows it. The job is then scored. The app also retries waiting jobs after every scan, so adding a company's board later recovers its jobs.

### Step 6: Add Company Job Boards (Optional, recommended)
Boards are scanned for new jobs, and they supply full descriptions for LinkedIn alert jobs from the same company. Add them to `.env`, then restart:
```
GREENHOUSE_BOARDS=company1,company2
LEVER_SITES=company3=Company Three Technologies
```
- Greenhouse: use the name after `boards.greenhouse.io/` in the company's job page address. The app reads the company name from Greenhouse.
- Lever: use the name after `jobs.lever.co/` in the company's job page address. Add `=Company Name`, written as LinkedIn writes it, because Lever does not give the name.

### Get Telegram Alerts (Optional)
1. In Telegram, open **@BotFather**, send `/newbot`, and copy the token it gives you.
2. Open your new bot and send it any message.
3. Open `https://api.telegram.org/bot<your token>/getUpdates` in a browser and copy the number after `"chat":{"id":`.
4. Add both to `.env`, then restart with `stop.bat` and `start.bat`:
   ```
   TELEGRAM_BOT_TOKEN=your_token
   TELEGRAM_CHAT_ID=your_chat_id
   ```

You get a message for each new match and when a scan fails. Anyone with the token can control the bot, so keep it secret.

### Add a Single Job by Hand
```cmd
curl -X POST http://localhost:8080/api/jobs/manual -H "Content-Type: application/json" -d "{\"title\":\"Java Developer\",\"company\":\"Acme\",\"location\":\"Chennai\",\"description\":\"Full job description\",\"url\":\"https://example.com/job/1\",\"postedAt\":\"2026-11-02\"}"
```
The job waits in memory until the next scan, so run `run-scan.bat` before restarting the app. `postedAt` is optional; without it the job goes to manual review, because the app does not guess posting dates.

### Add a Missing Description
```cmd
curl -X POST http://localhost:8080/api/jobs/42/description -H "Content-Type: application/json" -d "{\"description\":\"The complete job description...\",\"sourceUrl\":\"https://example.com/job/42\",\"postedAt\":\"2026-11-02\"}"
```
This is what the dashboard's **Add Description** button does. The description must be at least 100 characters.

---

## 3. Automated Operation & Output Files

Every 12 hours (at 08:00 AM and 08:00 PM IST), Smart Job Finder scans your inbox and configured ATS sources. If the PC was off at scan time, it scans when it next starts, as long as the last good scan is over 12 hours old and a resume is uploaded.

Jobs up to 72 hours old are considered. Change this with `MAX_JOB_AGE_HOURS` in `.env` (for example `24`). Only a posting date stated by the job's source counts: from Greenhouse, Lever, "3 hours ago" in the alert email, or a date you enter. A job without one goes to manual review instead of being rejected, and the date the alert email arrived is never used as the posting date.

Skills in a "nice to have" section, or in a sentence marked "preferred" or "a plus", barely change the score. Those missing from your resume are listed as `(nice to have)`.

Output files are generated in `./output/`:

| File | Content | Format |
|---|---|---|
| `output/matched_jobs.txt` | Automatically qualified jobs (score >= 90% and passed all mandatory gates) | UTF-8 Plain Text, formatted specifically for Windows Notepad |
| `output/near_miss_jobs.txt` | Jobs scoring 75-89%, with the skills they are missing | Plain Text |
| `output/manual_review_jobs.txt` | Incomplete jobs requiring human verification (e.g., partial email snippet without full description, or missing posting date) | Plain Text |
| `output/all_scanned_jobs.csv` | Complete historical audit log of every discovered posting | RFC-4180 CSV |
| `output/scan_summary.txt` | Summary report of the latest scan execution with counts and statuses | Plain Text |

### Example `output/matched_jobs.txt` Entry
```
================================================
SMART JOB FINDER
MATCHED JOBS
================================================

Date: 30-10-2026

1. Java Backend Developer

Company: ABC Technologies
Location: Chennai
Work Mode: Hybrid
Experience: 1-3 Years
Match Score: 94%
Posted: 4 hours ago

Matched Skills:
Java, Spring Boot, REST APIs, Microservices, Spring Data JPA, MySQL

Missing Skills:
Docker

Salary:
Not disclosed

Source:
LINKEDIN_EMAIL

Job URL:
https://www.linkedin.com/jobs/view/3891029384

------------------------------------------------
```

---

## 4. REST API Reference

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/api/health` | Application status, active profile version, and scan state |
| `POST` | `/api/scan/run` | Triggers an immediate on-demand job scan |
| `GET` | `/api/scan/history` | Returns the 20 most recent scan execution audit records |
| `GET` | `/api/jobs` | Lists all discovered jobs sorted by creation date |
| `GET` | `/api/jobs/matched` | Lists only qualified jobs (score >= 90%) |
| `GET` | `/api/jobs/near-miss` | Lists jobs that just missed the score (75-89%) |
| `GET` | `/api/jobs/manual-review` | Lists jobs requiring manual inspection |
| `GET` | `/api/jobs/{id}` | Detailed job information including full match score breakdown |
| `POST` | `/api/jobs/manual` | Queues one job, given as JSON, for the next scan |
| `POST` | `/api/jobs/{id}/description` | Saves a pasted full description for a stored job and scores it again |
| `POST` | `/api/jobs/recover` | Retries the description sources for all jobs still without a description |
| `GET` | `/api/jobs/awaiting-description` | Lists jobs still waiting for a full description |
| `POST` | `/api/gmail/authorize` | Opens Google sign-in and stores a new Gmail token. Waits up to 5 minutes |
| `POST` | `/api/resume/upload` | Multipart file upload endpoint for PDF and DOCX resumes |
| `GET` | `/api/resume/profile` | Shows the current active candidate profile and extracted skills |
| `GET` | `/api/config` | Shows editable non-sensitive candidate preferences and thresholds |

---

## 5. Troubleshooting

- **Port 8080 already in use**:
  Run `stop.bat` to stop Smart Job Finder, or change `PORT` in `.env`. `stop.bat` never stops other applications.
- **Scan finds 0 jobs**:
  Read the problems shown by `run-scan.bat`, on the dashboard, or in `output/scan_summary.txt`. They name any failed source, or say that no source is set up.
- **Gmail token expired**:
  Call `POST /api/gmail/authorize` again. Google expires tokens after 7 days while the OAuth app is in Testing status.
- **Many jobs wait for a description**:
  Their companies are not in `GREENHOUSE_BOARDS` or `LEVER_SITES`, or the company name or title differs. Add the boards, or paste descriptions on the dashboard.
- **Gmail scan returns 0 jobs**:
  Verify that your LinkedIn alerts are arriving in Gmail from `jobalerts-noreply@linkedin.com` and that `credentials.json` is placed in `./credentials/`.
- **App does not start**:
  Check `logs\startup-error.log` and `logs\startup.log`. The app needs Java 17 or newer; set `JAVA_HOME` if another version is the default.
- **Database connection error**:
  By default, Smart Job Finder connects to MySQL at `localhost:3306`. Ensure MySQL service is running or customize credentials in `.env`.

