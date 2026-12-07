name: Android CI & Release Build

on:
  push:
    branches: [ main, master ]
  pull_request:
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: 17

      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: 8.9

      # Repoda gradlew / gradle-wrapper.jar yoksa otomatik üretir.
      - name: Gradle wrapper hazirla
        run: |
          if [ ! -f gradle/wrapper/gradle-wrapper.jar ]; then
            gradle wrapper --gradle-version 8.9
          fi
          chmod +x gradlew

      # 1. Debug APK Derleme
      - name: Debug APK derle
        run: ./gradlew assembleDebug --stacktrace

      - uses: actions/upload-artifact@v4
        with:
          name: rehber-debug-v1.0.${{ github.run_number }}
          path: app/build/outputs/apk/debug/rehber-debug.apk

      # 2. Keystore Oluşturma ve İmzalı Release APK Derleme
      - name: Imzali Release APK derle
        if: github.event_name != 'pull_request'
        env:
          KEYSTORE_PATH: ${{ github.workspace }}/app/release.jks
          KEY_STORE_PASSWORD: ${{ secrets.KEY_STORE_PASSWORD }}
          ALIAS: ${{ secrets.ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
        run: |
          echo "${{ secrets.SIGNING_KEY }}" | base64 -d > $KEYSTORE_PATH
          ./gradlew assembleRelease --stacktrace

      # 3. İmzalanmış Release APK'yı Artifact olarak yükleme
      - name: Imzali Release APK yukle
        if: github.event_name != 'pull_request'
        uses: actions/upload-artifact@v4
        with:
          name: rehber-release-v1.0.${{ github.run_number }}
          path: app/build/outputs/apk/release/rehber-release.apk
