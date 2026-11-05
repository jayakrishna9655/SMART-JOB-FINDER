-- Emails that gave no jobs were marked as read by mistake; forget them so they are read again
DELETE FROM processed_emails WHERE jobs_extracted_count = 0;
