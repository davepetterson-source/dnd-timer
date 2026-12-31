# Battery Ring

A home screen battery widget for Android. No adverts, no tracking, no internet permission.

The ring empties anticlockwise from 12 o'clock in 5% blocks: green, orange from 30%, red from 15% (set in `Ring.java`).
Tap it for the time left, or the time to full on charge (`Estimate.java`). Tap again while that shows for the battery page.
While charging it shows the time to full by itself, over a pulsing bolt.
Every push to this branch builds the APK, tries it on an emulator (`ci/test.py`) and publishes a release.
