Lekha Phase 0 spikes
====================

Nothing here needs installing and nothing uses the network.

1. Unzip lekha-spikes.zip to a local folder (not OneDrive).
2. Unzip each model zip INTO THAT SAME FOLDER, so you have models\<name>\...
3. Run record-sample.cmd   (60 s of your own speech)
4. Run run-spikes.cmd      (devices, Whisper, Nemotron; allow 10-20 minutes,
                            the first NPU compile can be slow)
5. Run run-loopback.cmd    (during a Teams test call with a headset; unplug and
                            replug the headset once)
6. Send back: spike-results\*.json, a note of anything that failed, whether the
   text printed on screen looked right, and whether antivirus or SmartScreen
   complained.

Do not send the .wav files.

Evaluation (spike 0.5): put about 10 clips as name.wav with name.txt next to
each in a folder called eval-private, then run:
    lekha-cli.exe eval --dir eval-private --models models
It prints only error rates, never the text.
