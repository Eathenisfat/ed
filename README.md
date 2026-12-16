# Tether

Lets you see your laptop's screen and control it from your phone, over the internet.

- `host/` runs on the laptop (Windows). It's a PowerShell script, so nothing needs installing.
- `relay/` is a small Cloudflare Worker that passes screen pictures and commands between the two.
- `android/` is the phone app. A built copy is in `Tether.apk`.

## Setup

### 1. Make a password
Pick a long random password. This one secret is used by the laptop and the phone.

### 2. Deploy the relay (Cloudflare, free)
1. Create a free account at cloudflare.com.
2. In the dashboard, go to Workers & Pages → Create → connect this GitHub repo, and set the root path to `relay`. Cloudflare reads `wrangler.toml` and deploys it.
3. Add the secret: Worker → Settings → Variables and Secrets → add `TETHER_TOKEN` as an encrypted value with your password.
4. Copy the Worker's address (it looks like `https://tether-relay.yourname.workers.dev`).

### 3. Set up the laptop
1. Copy `host/config.example.json` to `host/config.json`.
2. Put your Worker address in `relayUrl` and the password in `token`.
3. Press Win + R, type `shell:startup`, and press Enter. In that folder, create a shortcut with this target (edit the path to match where you saved the files):

   `powershell.exe -WindowStyle Hidden -ExecutionPolicy Bypass -File "C:\path\to\host\tether-host.ps1"`

4. Sign out and back in, or double-click the shortcut once to test it.
5. Settings → System → Power: set "When I close the lid" to **Do nothing**, and plug the laptop in.

The laptop must stay unlocked. The script can't type a password on the lock screen.

### 4. Set up the phone
1. Download `Tether.apk` to your phone and open it. Android will ask you to allow installs from that app (Chrome or Files). Allow it, then tap Install.
2. Open Tether, type in your Worker address and password, and tap Connect.

Using it:
- Tap to left-click. Hold for half a second to right-click, or tap **Right** and then tap.
- Swipe up or down to scroll.
- **Type** sends text. The other buttons are Enter, Delete, Tab, Esc, Copy, Paste, Undo and Alt+Tab.
- **Setup** changes the address or password.

The app's source is in `android/`. To rebuild it, run `./gradlew assembleDebug` in that folder (needs the Android SDK).

## Making it smoother

The laptop sends the screen over and over, and a few settings in `config.json` control the balance between smoothness and how hard it works:

- `targetFps`: how many frames per second to aim for. Higher is smoother but uses more CPU and more of your phone's data. Start at 8 and raise it until the laptop gets warm or the fans speed up, then come back down.
- `maxBusy`: a safety limit, from 0 to 1, on how much of the time the laptop may spend making frames. `0.5` means at most about half of one CPU core, so a weak laptop can't be overloaded even if `targetFps` is set high. Leave it at 0.5 unless the picture feels capped; then try 0.7.
- `maxWidth`: the width the screen is shrunk to before sending. Your screen is 1366 wide, so 1366 means no shrinking (sharpest, a bit more data). If the picture is slow to arrive at school, try 1024 for smaller, faster frames.
- `jpegQuality`: 1 to 100. Lower means blurrier but smaller and faster. 40 is a good middle. Try 30 if the network is the holdup.

When the screen isn't changing, the laptop stops sending and your phone stops downloading, so a still screen costs almost nothing.

## If the phone says "PC is off"
1. Look in the `host` folder for `tether-host.log`. It says why the script stopped or what keeps failing. For example, `401 (Unauthorized)` means the password in `config.json` doesn't match `TETHER_TOKEN` on the relay.
2. If there's no log, the script never started. Open PowerShell in the `host` folder and run it with its window showing:

   `powershell -ExecutionPolicy Bypass -File .\tether-host.ps1`

3. Check that the file is really named `config.json`. Notepad sometimes saves it as `config.json.txt`.

## Notes
- The relay passes your screen through Cloudflare. Don't use it for anything you wouldn't want someone else to see.
- To change the password, update `TETHER_TOKEN` on the relay and `token` in `config.json`.
- I cannot read your tokens and take control of your pc, but still do not download this unless you read the entire codebase.
