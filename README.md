<p align="center">
  <img src="Assets/logo.png" alt="FeistelTwistBox logo">
</p>

<h1 align="center">FeistelTwistBox</h1>

<p align="center">
  A lightweight Java Swing desktop tool implementing a 16-round Feistel network cipher in CBC mode with a custom TwistBox substitution layer.
</p>

## Features

- **Live Text Mode:** Real-time Base64 encryption while you type (runs off the UI thread so large pastes stay
  responsive), with one-click paste, random 8-byte key generation, and copy buttons.
- **File Mode:** Streaming encrypt, decrypt, and verify operations for arbitrarily large files using Base64-wrapped CBC
  streams.
- **Quick Mode Switcher:** Full-width top toggle button keeping a consistent `450×300` window size between modes.
- **UTF-8 Key Enforcement:** Live 8-byte UTF-8 key limit in Text mode and safe zero-padded key loading for file
  operations.
- **CLI Support:** Run directly from the command line with file paths and an optional config action (`encrypt`,
  `decrypt`, or `verify`).

## Usage

### Build & Run from Source

Requires JDK 8+ (tested with Corretto 17/19):

```bash
mkdir -p bin
javac --release 8 -d bin src/*.java
java -cp bin FeistelMainGui
```

### Command-Line Arguments

- **GUI with default files (`p.txt`, `c.txt`, `k.txt`):**
  ```bash
  java -cp bin FeistelMainGui
  ```
- **GUI with custom file paths:**
  ```bash
  java -cp bin FeistelMainGui <plainTextPath> <cipherTextPath> <keyPath>
  ```
- **Automatic headless-action mode:**
  ```bash
  java -cp bin FeistelMainGui <plainTextPath> <cipherTextPath> <keyPath> <configPath>
  ```
  where `<configPath>` contains one of: `encrypt`, `decrypt`, or `verify`.

## Releases

GitHub Actions builds a runnable `FeistelTwistBox.jar` and a bundled Windows app image (`FeistelTwistBox-win-x64.zip`)
on every `v*` tag push.

> **Note:** FeistelTwistBox is an educational custom cipher with a fixed initial IV (`"UUUUUUUU"`) and is not intended
> for protecting sensitive production data.
