# LINKEDIN JOB ALERT CONFIGURATION GUIDE

## 1. Overview and Compliance Notice

Smart Job Finder reads your LinkedIn alert emails through the read-only Gmail API. It never opens LinkedIn pages, never logs in, and never uses your LinkedIn account.

Each alert job keeps its title, company, location, email preview and link. Its full description comes from the company's Greenhouse board, Lever site or published job feed when you list them in `.env`. When none has it, the job is not scored and waits in manual review until you paste the description on the dashboard (**Add Description**). See the [User Guide](USER_GUIDE.md#how-linkedin-email-jobs-get-their-description).

> **Important**: LinkedIn controls when it generates and dispatches alert emails. While Smart Job Finder checks your inbox automatically every 12 hours (at 08:00 AM and 08:00 PM IST), LinkedIn typically delivers alerts once per day or as new jobs are posted.

---

## 2. Step-by-Step Setup in LinkedIn

Log in to your LinkedIn account on your browser and follow these steps to configure your alerts:

### Step 1: Navigate to Jobs
Go to [https://www.linkedin.com/jobs/](https://www.linkedin.com/jobs/)

### Step 2: Configure the 6 Target Job Alerts
For each of the target queries below:

1. **Enter Keyword & Location**:
   - `Java Developer` — Location: `Chennai, Tamil Nadu, India`
   - `Java Backend Developer` — Location: `Chennai, Tamil Nadu, India`
   - `Spring Boot Developer` — Location: `Chennai, Tamil Nadu, India`
   - `Java Full Stack Developer` — Location: `Chennai, Tamil Nadu, India`
   - `Java Developer` — Location: `India` (Set filter: *Remote*)
   - `Spring Boot Developer` — Location: `India` (Set filter: *Remote*)

2. **Apply Filters on LinkedIn**:
   - **Date Posted**: Select `Past Week` or `Past 24 hours` (Smart Job Finder rejects jobs older than its age limit, 72 hours by default).
   - **Experience Level**: Check `Entry level` and `Associate` (0–3 years).
   - **Job Type**: Check `Full-time`.
   - **On-site/Remote**:
     - For Chennai searches: Select `On-site` and `Hybrid`.
     - For India searches: Select `Remote`.

3. **Enable Job Alert**:
   - At the top of the search results, toggle the **"Set alert"** switch to **ON**.
   - In the pop-up modal:
     - **Job alert frequency**: Select `Daily`.
     - **Get notified via**: Check `Email` (ensure your registered LinkedIn email address matches your Gmail address).
   - Click **Save**.

---

## 3. Verifying Email Delivery

1. Check your Gmail inbox for incoming emails from `jobalerts-noreply@linkedin.com`.
2. Subject lines typically read:
   - *"30+ new jobs for 'Java Backend Developer' in Chennai"*
   - *"New jobs match your alert for 'Spring Boot Developer'"*
3. When received, Smart Job Finder's scheduled scan (or manual scan via `run-scan.bat`) will automatically detect, parse, score, and record matching jobs.

