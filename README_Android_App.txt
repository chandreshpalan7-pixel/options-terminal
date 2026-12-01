===========================================================================
  INDIAN INDICES OPTIONS STRATEGY TERMINAL (117 STRATEGIES) — ANDROID APP
  Prepared by CA Chandresh Palan | Version 6.5 (v65)
===========================================================================

WHAT'S SPECIAL ABOUT THIS ANDROID BUILD
---------------------------------------------------------------------------
1. Built-In On-Device Multi-Broker CORS Bridge (LocalBrokerServer.java):
   - Runs automatically inside the Android app on http://127.0.0.1:8765/
   - Connects directly to Angel One, DhanHQ, Upstox, Zerodha, and Fyers APIs
     from your phone with ZERO CORS errors and NO external PC needed!
   - Streams & caches Angel One's 45 MB OpenAPIScripMaster.json using <2 MB
     RAM (Android JsonReader) for instant NFO/BFO option token lookup.
   - Tip: Inside the app's Broker Hub, select "Local Python Bridge" routing
     (http://localhost:8765/proxy) to route any broker call through the
     phone's built-in bridge!
2. Persistent Storage:
   - Saved broker tokens, custom strategies, expiry holiday rules, and
     themes (Midnight / OLED / Emerald) persist across app restarts.
3. Native Android Downloads & File Picker:
   - Export CSV, Download HTML, and Demo Script save directly to your
     phone's Downloads folder.
   - Load Local JSON opens Android's native file picker.


HOW TO GENERATE YOUR .APK FILE
---------------------------------------------------------------------------

METHOD 1 — ANDROID STUDIO (FASTEST ON PC / MAC)
1. Extract this ZIP folder.
2. Open Android Studio -> File -> Open -> select the extracted folder
   "Indian_Options_Strategy_Terminal_Android".
3. Wait for Gradle Sync to finish.
4. Click: Build -> Build Bundle(s) / APK(s) -> Build APK(s).
5. Copy "app/build/outputs/apk/debug/app-debug.apk" to your Android phone
   and tap to install!
   (For Google Play Store or client distribution, use:
    Build -> Generate Signed App Bundle / APK.)

METHOD 2 — NO ANDROID STUDIO NEEDED (FREE CLOUD APK VIA GITHUB ACTIONS)
1. Create a new private repository on GitHub.com.
2. Upload the contents of "Indian_Options_Strategy_Terminal_Android"
   (including the ".github" folder).
3. Open the "Actions" tab -> run "Build Android APK".
4. In ~2 minutes, download "Indian-Options-Strategy-Terminal-v65-APK"
   containing your ready-to-install .apk!
