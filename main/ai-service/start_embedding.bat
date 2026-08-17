@echo off
cd /d E:\paperX\.worktrees\dynamic-pdf-highlights\main\ai-service
call D:\anaconda3\Scripts\activate.bat paperx-ai
start /b python run_consumer.py embedding > tmp_embedding.log 2>&1
