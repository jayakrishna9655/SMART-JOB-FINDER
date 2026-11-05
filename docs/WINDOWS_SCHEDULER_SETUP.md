# WINDOWS TASK SCHEDULER SETUP GUIDE

## 1. Overview

Smart Job Finder is engineered to run as a continuous background daemon on Windows 10/11. It executes scan runs every 12 hours (at 08:00 AM and 08:00 PM IST) using Spring Scheduler.

Configuring Windows Task Scheduler ensures:
- The application automatically launches when Windows boots or when you log in.
- Automatic restart if the process crashes or terminates unexpectedly.
- Background operation completely independent of IDEs or terminal windows.

---

## 2. Setting Up Windows Task Scheduler

### Step 1: Open Task Scheduler
- Press `Win + R`, type `taskschd.msc`, and press **Enter**.

### Step 2: Create a New Task
1. In the right panel ("Actions"), click **Create Task...** (do not choose Basic Task).
2. In the **General** tab:
   - **Name**: `SmartJobFinder-BackgroundDaemon`
   - **Description**: `Automated 12-hour LinkedIn and ATS job discovery and resume matcher`
   - **Security options**: Select **Run only when user is logged on** (or *Run whether user is logged on or not* if you prefer headless operation without a desktop window).
   - Check **Run with highest privileges**.

### Step 3: Configure the Trigger (Startup / Login)
1. Go to the **Triggers** tab and click **New...**.
2. Set **Begin the task**: `At log on` (or `At startup`).
3. Under Settings: Select **Any user** or your specific user.
4. Click **OK**.

### Step 4: Configure the Action (Start Script)
1. Go to the **Actions** tab and click **New...**.
2. **Action**: `Start a program`.
3. **Program/script**:
   ```
   cmd.exe
   ```
4. **Add arguments (optional)**:
   ```
   /c start.bat
   ```
5. **Start in (optional)**:
   ```
   <project folder>
   ```
   *(Crucial: You must specify the working directory so relative paths for logs and files resolve correctly).*
6. Click **OK**.

### Step 5: Configure Automatic Failure Recovery
1. Go to the **Settings** tab:
   - Check **Allow task to be run on demand**.
   - Check **Run task as soon as possible after a scheduled start is missed**.
   - Check **If the task fails, restart every**: Set to `1 minute`.
   - **Attempt to restart up to**: Set to `3 times`.
   - Uncheck **Stop the task if it runs longer than**.
2. Click **OK** to save the task.

---

## 3. Operational Tasks

### How to Check if the Application is Running
Open PowerShell or Command Prompt:
```cmd
netstat -aon | findstr :8080
```
If a process is listening on `127.0.0.1:8080`, Smart Job Finder is actively running.

### How to View Logs
All log files are stored in `logs/`:
- General application activity: `logs/application.log`
- Scan runs and job counts: `logs/job-scan.log`
- Errors and exceptions: `logs/error.log`
- Java startup output: `logs/startup.log`, `logs/startup-error.log`

To stream logs in real time via PowerShell:
```powershell
Get-Content logs\application.log -Wait -Tail 50
```

### How to Stop the Application Safely
Double-click `stop.bat` in the project root:
```cmd
<project folder>\stop.bat
```
This stops the Smart Job Finder process, found by its JAR name, and leaves other applications alone.

### How to Trigger an Immediate On-Demand Scan
Double-click `run-scan.bat`:
```cmd
<project folder>\run-scan.bat
```
This calls `POST http://localhost:8080/api/scan/run` and prints the discovered, qualified, and rejected job counts in the terminal.

