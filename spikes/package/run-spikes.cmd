@echo off
rem Spikes 0.1 to 0.3. Results go to spike-results\.
cd /d "%~dp0"
if not exist sample_60s.wav (
  echo sample_60s.wav is missing. Run record-sample.cmd first.
  pause
  exit /b 1
)
spike-devices.exe
spike-whisper.exe
spike-nemotron.exe
echo.
echo Done. Share the .json files in spike-results\ ^(they hold no transcript text^).
pause
