# GMAIL OAUTH 2.0 READ-ONLY SETUP GUIDE

## 1. Overview and Security Policy

Smart Job Finder connects to Gmail via the official Google API Client using **read-only permissions** (`https://www.googleapis.com/auth/gmail.readonly`).

- The application **never** requires, stores, or transmits your Gmail password.
- Access tokens are stored locally on your machine in `./credentials/tokens/` with restricted file permissions.
- Client secret files and tokens are excluded from version control via `.gitignore`.

---

## 2. Step-by-Step Google Cloud Project Setup

### Step 1: Create a Project in Google Cloud Console
1. Navigate to the [Google Cloud Console](https://console.cloud.google.com/).
2. Click the project dropdown in the top bar and select **New Project**.
3. Name your project (e.g., `SmartJobFinder-Personal`) and click **Create**.

### Step 2: Enable the Gmail API
1. In the search bar at the top, search for **Gmail API**.
2. Click **Enable**.

### Step 3: Configure the OAuth Consent Screen
1. On the left navigation menu, go to **APIs & Services > OAuth consent screen**.
2. Select **External** (or Internal if using Google Workspace) and click **Create**.
3. Fill in:
   - **App name**: `Smart Job Finder`
   - **User support email**: Your Gmail address
   - **Developer contact information**: Your Gmail address
4. Click **Save and Continue**.
5. Under **Scopes**, click **Add or Remove Scopes**:
   - Filter and select: `https://www.googleapis.com/auth/gmail.readonly` (Read-only access to messages and metadata).
6. Click **Update** and then **Save and Continue**.
7. Under **Test users**, click **Add Users** and enter your personal Gmail address.
8. Click **Save and Continue**.

### Step 4: Create OAuth 2.0 Client ID Credentials
1. Go to **APIs & Services > Credentials**.
2. Click **+ CREATE CREDENTIALS** and select **OAuth client ID**.
3. Set **Application type** to: **Desktop app**.
4. Name it: `SmartJobFinder-Client`.
5. Click **Create**.
6. A dialog appears. Click **DOWNLOAD JSON**.

---

## 3. Installing Credentials in Smart Job Finder

1. Rename the downloaded file to: `credentials.json`.
2. Move `credentials.json` into the `credentials/` folder inside your project workspace:
   ```
   <project folder>\credentials\credentials.json
   ```
3. Start the application with `start.bat`.
4. Run this command to authorize read-only access to Gmail:
   ```cmd
   curl -X POST http://localhost:8080/api/gmail/authorize
   ```
   A browser opens a Google sign-in window. If it does not, copy the sign-in address from `logs\startup.log`. The command waits up to 5 minutes.
5. Log in with your Gmail account and click **Allow**.
6. The authorization token will be saved automatically in `./credentials/tokens/`.
7. Scans now read Gmail in the background without browser prompts.

**Token expiry:** while your OAuth app is in **Testing** status, Google expires its tokens after 7 days. The scan then reports a Gmail failure on the dashboard and in `output/scan_summary.txt`. Run the command in step 4 again, or set the app to **In production** on the OAuth consent screen. For personal use you can click through Google's "unverified app" warning.

