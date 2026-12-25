# Build Subham AI 3.0 using only your phone

**Already built version 1?** Do not repeat the setup. In your repository: Add file > Upload files > choose the new SubhamAI.zip > Commit. Wait for the green tick, then install the new APK from Releases over the old app. Your data stays.

1. Make a free account at github.com (use the browser, not the GitHub app).
2. Create a new repository. Choose **Private**, and tick "Add a README".
3. Add file > Upload files > choose SubhamAI.zip (do not unzip it) > Commit.
4. Add file > Create new file. Type this as the name, including the slashes:
   `.github/workflows/build.yml`
   Paste everything in the box below, then Commit.
5. Open the Actions tab and wait for a green tick (usually a few minutes).
   A red cross means the build failed: send Claude a screenshot of the red error lines.
6. Open Releases, tap SubhamAI.apk, and allow "install from this source".

```yaml
name: Build APK
on: [push, workflow_dispatch]
permissions:
  contents: write
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v5
      - run: if [ -f SubhamAI.zip ]; then unzip -o SubhamAI.zip -x '.github/*'; fi
      - uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: 17
      - uses: gradle/actions/setup-gradle@v5
        with:
          gradle-version: '8.11.1'
      - run: gradle assembleDebug --no-daemon
      - run: cp app/build/outputs/apk/debug/app-debug.apk SubhamAI.apk
      - run: gh release create "build-${{ github.run_number }}" SubhamAI.apk --title "Subham AI build ${{ github.run_number }}" --notes "Open SubhamAI.apk on your phone to install."
        env:
          GH_TOKEN: ${{ github.token }}
```

## First run
- Get a key at aistudio.google.com (you must be 18 or older; otherwise ask a parent).
- In the app: Settings > paste key > Save. Never put the key on GitHub.
- For Hindi voice, install Hindi speech data in your phone's text-to-speech settings.
- For on-time reminders: phone Settings > Apps > Subham AI > Alarms & reminders > Allow.

## Optional permissions
- Weather: More > Settings > Use my location.
- Notification access: More > Device > Notification access. On Android 13 or newer, a sideloaded app may show this greyed out. Open phone Settings > Apps > Subham AI > menu (three dots) > Allow restricted settings, then try again.
