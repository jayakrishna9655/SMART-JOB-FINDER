# Smart Job Finder: Complete Setup Guide

This guide takes you from nothing to a working app, one step at a time. Each step also says **why** you are doing it.

**Important:** the app's automated tests pass, but the full setup has not yet been tried with a real Gmail account, Telegram bot and MySQL database. Part 11 tests each of these. If a step does not work, save the logs listed in Part 12 and use them to find the problem.

---

## Contents

1. [What the app does](#part-1-what-the-app-does)
2. [What you need](#part-2-what-you-need)
3. [Check Java and MySQL](#part-3-check-java-and-mysql)
4. [Create your settings file](#part-4-create-your-settings-file)
5. [Start the app and upload your resume](#part-5-start-the-app-and-upload-your-resume)
6. [Connect LinkedIn job alerts to your email](#part-6-connect-linkedin-job-alerts-to-your-email)
7. [Connect Gmail](#part-7-connect-gmail)
8. [Connect Telegram (optional)](#part-8-connect-telegram-optional)
9. [Run your first real scan](#part-9-run-your-first-real-scan)
10. [Daily use](#part-10-daily-use)
11. [Test cases](#part-11-test-cases)
12. [When something goes wrong](#part-12-when-something-goes-wrong)
13. [Keep your account safe](#part-13-keep-your-account-safe)

---

## Part 1: What the app does

```
LinkedIn sends job alert emails to your Gmail
        |
The app reads those emails and takes each job's link
        |
The app looks for each job's full description on the company's Greenhouse or Lever board
(it never opens LinkedIn pages; if no board has the job, you paste the description on the dashboard)
        |
The app removes clear mismatches, then scores the rest against your resume
        |
Results are saved in the database and in text files, with links
        |
Telegram tells you about new matches (optional)
```

The app **finds and sorts jobs. You still apply yourself.**

| Result | Meaning | Where the link is saved |
|---|---|---|
| `QUALIFIED` | Scored 90 or more: a good match | Database, `output\matched_jobs.txt` |
| `NEAR_MISS` | Scored 75 to 89: nearly a match | Database, `output\near_miss_jobs.txt` |
| `NEEDS_MANUAL_REVIEW` | The app could not read enough details, so you check it | Database, `output\manual_review_jobs.txt` |
| `NOT_QUALIFIED` | Low score, or the job is outside India | Database |
| `REJECTED` | Failed a basic check, such as too much experience required | Database |

All of these also go into `output\all_scanned_jobs.csv`.

---

## Part 2: What you need

| You need | Why |
|---|---|
| The whole `sodaAij` folder | It contains the app. The built app is `target\smart-job-finder-1.0.0.jar`. |
| Java 17 or newer | The app is written in Java and cannot run on older versions. |
| MySQL 8 | This is where the app stores jobs, your resume details and scan history. |
| A Gmail account | LinkedIn sends the job alerts here, and the app reads them from here. |
| A LinkedIn account | It creates the job alerts. |
| Your resume as `.pdf` or `.docx` | The app compares each job with your skills and experience. |
| Telegram on your phone (optional) | So you hear about new matches right away. |

You only need Maven if the `target` folder is missing, or if you want to run the automated tests (Part 11, Group H).

---

## Part 3: Check Java and MySQL

**Why:** most first-time failures come from a wrong Java version or MySQL not running, so check these first.

### Check Java

Open **Command Prompt** and run:

```cmd
java -version
```

You should see version `17` or higher.

If you see a lower version but Java 17 is installed, point the app to it. Use your own Java folder in this command:

```cmd
setx JAVA_HOME "C:\Program Files\Java\jdk-17"
```

Close Command Prompt and open a new one, because `setx` only affects new windows.

### Check MySQL

1. Press **Windows + R**, type `services.msc` and press Enter.
2. Find the service whose name starts with **MySQL**.
3. Its status should be **Running**. If it is not, right-click it and choose **Start**.

Make sure you know your MySQL `root` password. You do not need to create a database, because the app creates `smart_job_finder` by itself.

---

## Part 4: Create your settings file

**Why:** your passwords and personal settings live in a file called `.env`, separate from the code. That keeps them out of any zip you share.

1. Open Command Prompt in the project folder. Use your own path:
   ```cmd
   cd /d F:\Sodatra\sodaAij
   ```
2. Copy the example file:
   ```cmd
   copy .env.example .env
   ```
3. Open it:
   ```cmd
   notepad .env
   ```
4. Change this line to your real MySQL password:
   ```
   DB_PASSWORD=your_mysql_password
   ```
5. Save and close.

**Good to know:**
- Put your value straight after `=`, without quotes.
- If your password contains a backslash `\`, write it twice: `\\`.
- The app only reads `.env` when it starts. After any change, run `stop.bat` and then `start.bat`.

### Other settings

You can leave these as they are.

| Setting | Default | What it does |
|---|---|---|
| `MINIMUM_MATCH_SCORE` | `90` | The score a job needs to be a good match |
| `NEAR_MISS_SCORE` | `75` | The lowest score listed as a near miss |
| `MAX_JOB_AGE_HOURS` | `72` | Jobs older than this are rejected. Only a posting date stated by the job's source counts; without one, the job goes to manual review |
| `SCHEDULE_CATCH_UP_HOURS` | `12` | On start, scan right away if the last good scan is older than this. `0` turns it off |
| `GMAIL_MIN_INTERVAL_MS`, `GMAIL_MAX_MESSAGES_PER_MINUTE` | `1200`, `50` | How fast alert emails are read. Gmail allows about 100 full emails a minute, so this keeps to half. A scan of 300 new emails takes about 6 minutes |
| `GREENHOUSE_BOARDS`, `LEVER_SITES` | empty | Company job boards. They add jobs, and give full descriptions for LinkedIn alert jobs from the same company. Write `token=Company Name` when LinkedIn names the company differently |

Old `LINKEDIN_FETCH_DETAILS`, `LINKEDIN_REQUEST_DELAY_MS` and `LINKEDIN_MAX_FETCHES_PER_SCAN` lines are no longer used. You can delete them.

### Change the job preferences

Your experience (1.5 years) and preferred locations are in `src\main\resources\application.yml`. The default location rules are built around Chennai and Remote India. If your preferences are different, the app needs a rebuild after you change them.

---

## Part 5: Start the app and upload your resume

### Start the app

In Command Prompt, in the project folder:

```cmd
start.bat
```

Wait up to about 90 seconds. You should see:

```
[SUCCESS] Smart Job Finder is running.
Dashboard available at: http://localhost:8080/dashboard
```

**Why `start.bat` and not the jar directly:** it starts the app from the right folder so `.env` is found, picks the right Java, and waits until the app is ready. If you do run the jar yourself, first `cd` into the project folder.

The first start also creates the `credentials`, `output`, `logs` and `data\resume` folders, and creates the database tables.

### Upload your resume

1. Open **http://localhost:8080/dashboard** in your browser.
2. Click **Upload Resume** at the top.
3. Choose your `.pdf` or `.docx` file.
4. A message shows how many skills were found.

**Why upload before connecting Gmail:** each email is read only once. If a scan reads an email before your resume is uploaded, its jobs are scored against default skills and will not come back for rescoring.

**Check your skills:** the app can only recognise skills in its list, in `src\main\resources\skills-dictionary.yml`. To see what it found from your resume, open **http://localhost:8080/api/resume/profile**.

---

## Part 6: Connect LinkedIn job alerts to your email

**Why:** the app does not search LinkedIn. LinkedIn sends alert emails with new jobs, and the app starts from those emails. **No alerts means no LinkedIn jobs.**

### Step 1: Make LinkedIn send to the right Gmail

The alerts must arrive in the same Gmail account you connect in Part 7.

1. On LinkedIn, click **Me**, then **Settings & Privacy**.
2. Open **Sign in & security**, then **Email addresses**.
3. Make your Gmail the **primary** address. Add and verify it first if it is not listed.

### Step 2: Create the alerts

Go to **https://www.linkedin.com/jobs/** and search for each of these:

| Keyword | Location | Filter |
|---|---|---|
| Java Developer | Chennai, Tamil Nadu, India | On-site and Hybrid |
| Java Backend Developer | Chennai, Tamil Nadu, India | On-site and Hybrid |
| Spring Boot Developer | Chennai, Tamil Nadu, India | On-site and Hybrid |
| Java Full Stack Developer | Chennai, Tamil Nadu, India | On-site and Hybrid |
| Java Developer | India | Remote |
| Spring Boot Developer | India | Remote |

Change the locations to suit you. For each search:

1. Add the filters **Experience level: Entry level and Associate**, and **Job type: Full-time**.
   *Why: LinkedIn then sends fewer jobs that the app would reject anyway.*
2. Turn on the **Set alert** switch at the top of the results.
3. Set the frequency to **Daily** and turn on **Email**.
   *Why: the app only reads emails. A notification inside the LinkedIn app does not reach it.*

LinkedIn sometimes moves these buttons, so the names may be slightly different.

### Step 3: Check the emails arrive

Alerts can take a day or more to start. Search in Gmail for:

```
from:jobalerts-noreply@linkedin.com
```

**You should see job alert emails.** If they come from a different address, the app will not find them, because this is the exact address it searches for.

---

## Part 7: Connect Gmail

**Why:** the app needs your permission to read the alert emails. You do this through Google's official sign-in, so **the app never sees your Gmail password**, and it asks for read-only access.

Google changes these screens from time to time, so some names may differ.

### Step 1: Create a Google Cloud project

*Why: Google only gives this kind of access to a registered project. It is free for this use.*

1. Open **https://console.cloud.google.com/** and sign in with your Gmail.
2. Click the project list at the top, then **New Project**.
3. Name it `SmartJobFinder` and click **Create**.
4. Make sure the new project is selected at the top.

### Step 2: Turn on the Gmail API

1. In the top search bar, search for **Gmail API**.
2. Open it and click **Enable**.

### Step 3: Set up the consent screen

*Why: this is the screen you see when you approve access. You are both the app's owner and its only user.*

Go to **APIs & Services > OAuth consent screen**. It may also appear as **Google Auth Platform**.

1. Choose **External**.
2. App name: `Smart Job Finder`.
3. Enter your Gmail as the support email and the developer contact.
4. Under **Scopes** or **Data Access**, add:
   ```
   https://www.googleapis.com/auth/gmail.readonly
   ```
5. Under **Test users** or **Audience**, add your own Gmail address.

### Step 4: Download your credentials file

1. Go to **APIs & Services > Credentials**. It may also appear as **Clients**.
2. Click **Create Credentials**, then **OAuth client ID**.
3. For application type, choose **Desktop app**. Name it `SmartJobFinder`.
4. Click **Create**, then **Download JSON**.

### Step 5: Put the file in the project

1. Rename the file to exactly `credentials.json`.
2. Move it to:
   ```
   F:\Sodatra\sodaAij\credentials\credentials.json
   ```

**Watch out:** Windows can hide file extensions, so you may end up with `credentials.json.json`. In File Explorer, click **View** and tick **File name extensions** to check.

### Step 6: Sign in once

*Why: this gives the app a saved permission called a token, so later scans can run without you.*

With the app running, open Command Prompt and run:

```cmd
curl -X POST http://localhost:8080/api/gmail/authorize
```

1. A browser opens the Google sign-in page. **If it does not open**, look in `logs\startup.log` for an address starting with `https://accounts.google.com`, and open it yourself.
2. Sign in with the Gmail that receives your alerts.
3. Google may warn that the app is not verified. This is your own app, so click **Advanced**, then **Go to Smart Job Finder**.
4. Click **Allow**.

You have 5 minutes. When it works, the command shows:

```json
{"success":true,"message":"Gmail authorized."}
```

**Check it saved:** open `credentials\tokens` and look at the size of `StoredCredential`. A real sign-in makes it several hundred bytes. Exactly **82 bytes means the file is empty**, so run the command above again.

Running the command again is safe. Your saved permission is only replaced after a new sign-in succeeds. If you run the command, finish the sign-in in the browser, because the command keeps waiting for up to 5 minutes.

### Step 7: Stop the 7-day expiry

**Why:** while your Google app is in **Testing** mode, Google cancels the permission after 7 days, and scans start failing.

Choose one:

| Option | What to do | Good and bad |
|---|---|---|
| Publish the app (recommended) | On the consent screen, click **Publish app**. Then repeat Step 6 | No weekly sign-in. Google's "unverified" warning appears when you sign in |
| Stay in Testing | Repeat Step 6 every 7 days | Nothing to change, but you must remember |

---

## Part 8: Connect Telegram (optional)

**Why:** new jobs get many applicants quickly, so a message on your phone helps you apply early. You also hear when a scan fails.

**Why Telegram and not email:** sending email would need more Gmail permission. With Telegram, the app's Gmail access stays read-only.

### Step 1: Create your bot

1. In Telegram, search for **@BotFather**. Check for the blue tick.
2. Send `/newbot`.
3. Choose a name, such as `My Job Finder`.
4. Choose a username ending in `bot`, such as `myname_jobfinder_bot`.
5. BotFather gives you a **token** that looks like `123456789:ABCdefGhi...`. Copy it.

**Treat the token like a password.** Anyone who has it can control your bot.

### Step 2: Find your chat ID

*Why: the token says which bot sends the message, and the chat ID says who receives it.*

1. Open your new bot in Telegram and press **Start**, or send it any message.
2. Open this address in your browser, using your token. Keep the word `bot` in front of it:
   ```
   https://api.telegram.org/bot<your token>/getUpdates
   ```
3. Find the number after `"chat":{"id":`. That is your chat ID.

If the page shows an empty list, send the bot another message and refresh.

### Step 3: Add them to `.env`

```
TELEGRAM_BOT_TOKEN=123456789:ABCdefGhi
TELEGRAM_CHAT_ID=987654321
```

Then restart the app:

```cmd
stop.bat
start.bat
```

The app sends you messages only for **new** matches and failed scans. A quiet scan sends nothing, so test it with Group E in Part 11.

---

## Part 9: Run your first real scan

```cmd
run-scan.bat
```

You should see something like this. The numbers will differ:

```
[SUCCESS] Manual job scan completed with warnings.
Gmail emails read: 6
Discovered: 24
Descriptions from Greenhouse: 3 / Lever: 1
Recovered from earlier scans: 0
Waiting for a description: 15
Qualified (>=90%): 2
Near Misses: 1
Manual Review: 15
Rejected: 6
Duplicates skipped: 0
```

Jobs waiting for a description are normal. Their companies are not in your board lists, so the app could not find the full description.

Then check:

1. **http://localhost:8080/dashboard**: all jobs, with filters.
2. `output\scan_summary.txt`: the totals and any problems.
3. `output\matched_jobs.txt`: good matches, with links.
4. `output\near_miss_jobs.txt`: jobs that just missed, with their missing skills.

**To score the waiting jobs:** on the dashboard, click **Add Description** on a job, open its link in your browser, copy the full description, paste it, and add the posting date if the page shows one. The job is scored straight away. If many waiting jobs come from one company, find its Greenhouse or Lever board and add it to `.env`. The app retries waiting jobs after every scan, and **Retry Jobs Without Description** does it at once.

**If matches are few:** look at the near misses first. They show whether the scoring is too strict or your resume is missing skills.

---

## Part 10: Daily use

### When it scans

It scans by itself at **8 AM and 8 PM India time, but only while the app is running**. If your PC was off, it scans when the app next starts, as long as the last good scan is over 12 hours old and a resume is uploaded.

### Commands

| To do this | Run this |
|---|---|
| Start the app | `start.bat` |
| Stop the app | `stop.bat` |
| Scan right now | `run-scan.bat`, or **Run Scan Now** on the dashboard |
| Make a clean zip to share | `make-clean-zip.bat` |

### Start it automatically

**Why:** without this, you must remember to run `start.bat` after each restart. Follow `docs\WINDOWS_SCHEDULER_SETUP.md`, which uses Windows Task Scheduler to start the app when you log in.

### When your resume changes

Upload the new resume on the dashboard. Job boards are rescored on the next scan. LinkedIn email jobs that were already read are **not** rescored, because their emails are not read again.

### Add one job by hand

Use this for a job you found yourself. In PowerShell:

```powershell
$job = @{
  title       = "Java Developer"
  company     = "Company Name"
  location    = "Chennai"
  description = "Paste the full job description here"
  url         = "https://example.com/the-job-link"
} | ConvertTo-Json
Invoke-RestMethod -Method Post http://localhost:8080/api/jobs/manual -ContentType "application/json" -Body $job
```

Then run a scan. The job waits in memory, so it is lost if you restart before scanning.

---

## Part 11: Test cases

Do these in order, and tick each one as you go. Each group checks one part, so a failure tells you where the problem is.

**Before you start:** Groups C and E add fake jobs from `example.com` to your database and output files. The end of this part shows how to clear them.

### Group A: Basic setup

| ID | What to do | What you should see | If it fails |
|---|---|---|---|
| A1 | Run `java -version` | Version 17 or higher | See Part 3 |
| A2 | Check MySQL in `services.msc` | Status is **Running** | Start the service |
| A3 | Run `start.bat` | `[SUCCESS] Smart Job Finder is running.` | Read `logs\startup.log` and `logs\startup-error.log` |
| A4 | Open http://localhost:8080/api/health | `"status":"UP"` | The app is not running: repeat A3 |
| A5 | Open http://localhost:8080/dashboard | The dashboard page opens | Read `logs\error.log` |
| A6 | Run `start.bat` again | `Smart Job Finder is already running.` | A second copy should not start |
| A7 | Run `stop.bat`, then open the health address | `[SUCCESS] Stopped...`, and the page no longer opens | Check for a running `java.exe` in Task Manager |
| A8 | Run `start.bat` again | The app starts normally | Same as A3 |
| A9 | From a phone on your Wi-Fi, open `http://<your PC's IP>:8080/dashboard` | **The page must not open** | Check `SERVER_ADDRESS=127.0.0.1` in `.env` |

### Group B: Resume

| ID | What to do | What you should see | If it fails |
|---|---|---|---|
| B1 | Upload your resume on the dashboard | A success message with a skill count | Use a text-based PDF or DOCX. A scanned image has no text to read |
| B2 | Open http://localhost:8080/api/resume/profile | Your file name, experience and skills | Check that your resume names the skills clearly |
| B3 | Try to upload a `.txt` file through `curl -F "file=@notes.txt" http://localhost:8080/api/resume/upload` | An error message, and your active resume stays the same | Read `logs\error.log` |

### Group C: Scoring

**Why:** these use made-up jobs, so you can check the rules without waiting for real emails.

Open **PowerShell** and paste this once. It adds a command called `Add-TestJob`:

```powershell
function Add-TestJob($Title, $Location, $Description) {
  $job = @{
    title = $Title; company = "Test Company"; location = $Location; description = $Description
    url = "https://example.com/test/" + [guid]::NewGuid()
  } | ConvertTo-Json
  Invoke-RestMethod -Method Post http://localhost:8080/api/jobs/manual -ContentType "application/json" -Body $job
}
$goodJob = "Requirements:`nJava, Spring Boot, REST APIs, Microservices, MySQL.`nNeeds 1-3 years of experience. Work 5 days a week.`nBuild api, database, security, performance and backend features."
```

For each test, run the command, then run `run-scan.bat`, and find the job on the dashboard.

**These results assume your resume lists Java, Spring Boot, REST APIs, Microservices and MySQL.** If it does not, look at the job's score and missing skills to see why.

| ID | Command | What you should see | Rule being tested |
|---|---|---|---|
| C1 | `Add-TestJob "Java Backend Developer" "Chennai" $goodJob` | `QUALIFIED`, and listed in `output\matched_jobs.txt` | A good job is accepted |
| C2 | `Add-TestJob "Java Backend Developer" "Chennai" ($goodJob + "`nRequires 8+ years of experience.")` | `REJECTED` | Too much experience |
| C3 | `Add-TestJob "Java Backend Developer" "London, UK" $goodJob` | `NOT_QUALIFIED` | Jobs outside India cannot qualify |
| C4 | `Add-TestJob "Java Backend Developer" "Remote, United States" $goodJob` | `NOT_QUALIFIED` | Remote jobs outside India cannot qualify |
| C5 | `Add-TestJob "Front-End Developer" "Chennai" $goodJob` | `REJECTED` | Front-end roles are refused |
| C6 | `Add-TestJob "Python Developer" "Chennai" "Python and Django backend role building web services for a large platform."` | `REJECTED` | Java is required |
| C7 | `Add-TestJob "Java Backend Developer" "Chennai" ($goodJob + "`nNice to have:`nKafka`nKubernetes`nRedis")` | `QUALIFIED`, with `(nice to have)` next to skills you lack | Nice-to-have skills barely count |
| C8 | `Add-TestJob "Java Backend Developer" "Chennai" ($goodJob + "`nRequirements:`nKafka, Kubernetes, Redis, Jenkins, PostgreSQL, MongoDB")` | `NEAR_MISS`, listed in `output\near_miss_jobs.txt`, if your resume has none of those six skills | Near misses are recorded |
| C9 | `Add-TestJob "Java Backend Developer" "Unknown Location" $goodJob` | `NEEDS_MANUAL_REVIEW`, listed in `output\manual_review_jobs.txt` | Unknown locations need a person to check |

Also test these:

| ID | What to do | What you should see |
|---|---|---|
| C10 | Add a job with the same `url` twice, scanning after each | One row on the dashboard, and `Duplicates Skipped` of 1 in `output\scan_summary.txt` |
| C11 | Send a job with no description to `/api/jobs/manual` | A `400` error, and nothing is queued |

### Group D: LinkedIn and Gmail

| ID | What to do | What you should see | If it fails |
|---|---|---|---|
| D1 | Search Gmail for `from:jobalerts-noreply@linkedin.com` | Alert emails are listed | Finish Part 6, and allow time for alerts to start |
| D2 | Before signing in, with no `credentials.json`, run `curl -X POST http://localhost:8080/api/gmail/authorize` | `"success":false`, with a message saying the file was not found | This failure is expected |
| D3 | Add `credentials.json` and complete Part 7, Step 6 | `"success":true`, and a new `credentials\tokens` folder | See Part 12 |
| D4 | Run `run-scan.bat` | `Discovered` is above 0, and no Gmail problems | Read the `Problems` line |
| D5 | On the dashboard, look for a job whose source is `LINKEDIN_EMAIL` | The title, company and location are correct | LinkedIn's email format may differ from what the app expects, so keep a copy of one alert email's job section, with personal details removed, for fixing the parser |
| D6 | Open `http://localhost:8080/api/jobs/<job id>` for that job | `descriptionStatus` is `NEEDS_MANUAL_REVIEW` with `emailSnippet` filled, or `DESCRIPTION_AVAILABLE` if its company's board is listed | Check the `Problems` line |
| D7 | Open the job's link and compare with the app | They show the same job | The job link is being read wrongly |
| D8 | Run `run-scan.bat` again | The same emails are not processed again | Check `output\scan_summary.txt` |
| D9 | On the dashboard, click **Add Description** on a waiting job and paste its full description | The job shows a score, and its description is `MANUAL` | The text must be at least 100 characters |
| D10 | Search `logs\application.log` for `linkedin.com/jobs-guest` | Nothing is found: the app makes no LinkedIn page requests | Report it, as this must never happen |

### Group E: Telegram

| ID | What to do | What you should see | If it fails |
|---|---|---|---|
| E1 | Run C1 again with a new test job | A Telegram message with the title, score and link | Read the `Problems` line, then check the token and chat ID |
| E2 | Run `run-scan.bat` again with no new jobs | **No** new message for that job | Alerts should be for new matches only |
| E3 | Set `TELEGRAM_BOT_TOKEN=wrong`, restart, and repeat E1 | The scan still works, and `Problems` says `Telegram returned HTTP 401`. Put the correct token back and restart | A failed alert must never stop a scan |
| E4 | Set `GREENHOUSE_BOARDS=no-such-board-xyz-123`, restart, and run a scan when there are no new emails or jobs | `[ERROR] Manual job scan failed`, and a Telegram message about the failed scan. Clear the setting and restart | The failure message should reach you |

### Group F: Catch-up scan

| ID | What to do | What you should see |
|---|---|---|
| F1 | Stop the app, wait over 12 hours, and start it again | `logs\job-scan.log` or `logs\application.log` says `Running catch-up scan` |
| F2 | Stop and start the app soon after a good scan | No catch-up scan runs |

### Group G: Clean zip

| ID | What to do | What you should see |
|---|---|---|
| G1 | Run `make-clean-zip.bat` | `dist\smart-job-finder-source.zip` is created |
| G2 | Open the zip | It has no `.env`, `credentials`, `logs`, `output`, `data` or `target` |

### Group H: Automated tests (optional)

**Why:** these check the code rules quickly after any code change. They use a temporary test database, so they do not touch your real data, and they do not contact Gmail, LinkedIn or Telegram.

This needs [Maven](https://maven.apache.org/download.cgi) installed:

```cmd
mvn clean test
```

You should see:

```
Tests run: 121, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

If you get a `PKIX path building failed` error, run this first and try again:

```cmd
set MAVEN_OPTS=-Djavax.net.ssl.trustStoreType=Windows-ROOT
```

### Clear the test data

**This permanently deletes all stored jobs, scan history, your resume details and the record of which emails were read.** The next scan reads recent emails again.

1. Run `stop.bat`.
2. Open the MySQL command line and run:
   ```sql
   DROP DATABASE smart_job_finder;
   ```
3. Delete the files inside the `output` folder.
4. Run `start.bat` and upload your resume again.

---

## Part 12: When something goes wrong

### Where to look first

| File | What it tells you |
|---|---|
| `output\scan_summary.txt` | The result of the last scan and any problems. **Start here for scan problems** |
| `logs\startup-error.log` and `logs\startup.log` | Why the app did not start |
| `logs\error.log` | Errors while running |
| `logs\job-scan.log` | Details of each scan |

### Common problems

| Problem | Likely reason | Fix |
|---|---|---|
| `stopped while starting` or `did not become ready` | MySQL is off, the password is wrong, `.env` is missing, or Java is too old | Read `logs\startup.log`, then check Part 3 and Part 4 |
| `Access denied for user 'root'` | Wrong MySQL password | Fix `DB_PASSWORD` in `.env`, then restart |
| `UnsupportedClassVersionError` | Java is older than 17 | Set `JAVA_HOME` (Part 3) |
| Port 8080 already in use | Another app is using it | Set `PORT=8090` in `.env`, restart, and use `8090` in the addresses |
| `Application JAR file not found` | The `target` folder is missing | Copy it from the original folder, or install Maven |
| `Gmail OAuth credentials file not found` | The file is missing or badly named | See Part 7, Step 5 |
| `Gmail is not authorized yet` | No sign-in is saved in the folder the message names. `StoredCredential` at 82 bytes means it is empty | See Part 7, Step 6 |
| `No recent LinkedIn alert emails found` | You signed in with a different Gmail, or the alerts go elsewhere | Run Part 7, Step 6 again with the right account |
| `LinkedIn alert emails gave no jobs` | The app could not find job links in the emails | Send `logs\application.log` for checking. These emails are read again on the next scan |
| `stop.bat` says `Could not stop PID` | The app was started from an Administrator window | Run `stop.bat` from an Administrator window |
| Gmail worked, then fails after about 7 days | The Testing mode limit | See Part 7, Step 7 |
| `redirect_uri_mismatch` or `invalid_client` | Wrong client type | Create a **Desktop app** client and download the file again |
| `access_denied` on Google's page | Your Gmail is not a test user | Add it under **Test users** |
| Browser does not open for sign-in | Normal on some PCs | Use the address in `logs\startup.log` |
| `No job sources are enabled` | Gmail is not set up, and no boards are listed | Finish Part 7 |
| `Discovered: 0` with no problems | No new alert emails | Check D1, or wait for the next alert |
| `Gmail quota reached, so reading emails paused` | Gmail's per-minute limit was reached | Nothing is lost: emails already read are kept, and the rest are read on the next scan. Wait at least a minute before scanning again. If it keeps happening, raise `GMAIL_MIN_INTERVAL_MS` |
| `jobs are waiting for a full description` | No listed board has those jobs | Paste the descriptions on the dashboard, or add the companies' Greenhouse or Lever boards |
| `GREENHOUSE description lookup failed` | That board could not be read | Check the board name in `.env`. The other sources still ran |
| No Telegram message | No new matches, or wrong settings | Read the `Problems` line, and try E1 |
| `Telegram returned HTTP 401` | Wrong token | Copy the token from BotFather again |
| `Telegram returned HTTP 400` | Wrong chat ID, or you never messaged the bot | Message the bot, then repeat Part 8, Step 2 |
| Good jobs score low | Your resume does not name the skills | Compare the job's missing skills with your resume |

---

## Part 13: Keep your account safe

**What the app can and cannot do:**

- **Gmail:** the permission is read-only, so it cannot send, delete or change email. The app only searches for LinkedIn alert emails, but the permission you give Google technically covers your whole mailbox.
- **Password:** the app never sees your Gmail password.
- **LinkedIn:** the app never opens LinkedIn pages, never logs in and never uses your account. It only reads the alert emails LinkedIn sends you.
- **Your data:** your resume and job details stay in your own database and files.
- **Other people:** the app only opens on your own PC, because it has no login. Keep `SERVER_ADDRESS=127.0.0.1`.

**Why the app does not read LinkedIn pages:** LinkedIn's User Agreement restricts automatic reading of its pages, and LinkedIn refused the earlier attempts with `HTTP 429`. Descriptions now come only from public company boards, published feeds, or what you paste yourself.

**Never share or upload these:**

| Item | Why |
|---|---|
| `.env` | Holds your database password and Telegram token |
| `credentials\credentials.json` | Identifies your Google project |
| `credentials\tokens\` | **Gives read access to your Gmail** |
| `data\resume\` | Your personal details |
| `zip.zip` | The original zip, which still has old logs and the author's username |

To share the code, use `make-clean-zip.bat`, which leaves these out.

**To remove the app's Gmail access:** go to **https://myaccount.google.com/permissions**, find **Smart Job Finder** and remove its access. Then delete the `credentials\tokens` folder.

**If your Telegram token leaks:** send `/revoke` to @BotFather to get a new one, then update `.env` and restart.
