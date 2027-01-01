# Star Align

True-north compass and tilt meter for setting up an equatorial mount. No adverts, no tracking, no internet permission.

Lay the phone along the polar axis, top end up: match the heading to true north and the altitude to your latitude.
Tap the heading to switch between true and magnetic; it always opens on true.
`Aim.java` holds the sums, `Screen.java` draws everything, `MainActivity.java` reads the sensors.
Every push to this branch tests the sums, builds the APK, tries it on an emulator (`ci/test.py`) and publishes a release.
