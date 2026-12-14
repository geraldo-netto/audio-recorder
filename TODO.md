# TODO

## Open items

| id | status | severity | effort | description |
|---|---|---|---|---|
| FN-17 | open | low | medium | Pump drives MediaCodec synchronously. Each dequeue, queue and release call waits on the codec thread, about 5 per encoded frame. On the RugKing a 60 s AAC 128 kbps take still causes 271 capture-thread context switches per second, although timer wake-ups are down to about 20. Move the encoder to callback mode, keep the frame-count timestamps and 5-minute segments, and compare context switches and CPU against 271/s and 7.9% before merging. Worth doing only if battery life on long takes matters. |
| FN-18 | open | medium | small | Download storage, 5-minute segments and the capture tuning have only been verified on the RugKing Pad 2 Pro (Android 16). Run `ANDROID_SERIAL=5006AF1020012100 ./gradlew :app:checkDeviceCoverage` on the Armor 26 Ultra (Android 13) and record one take over 5 minutes to confirm two decodable files whose durations add up to the take. |
| FN-19 | open | medium | small | The single-column layout has never been checked on a phone. Screenshot ready, recording and saved states in portrait and landscape on the Armor 26 Ultra, at default and largest font size. In landscape, the folder and Last recording sections are expected to fall below the fold; fix what blocks recording or finding the saved file. |
| FN-20 | open | low | small | The main screen shows the default folder as "Download", but the Files app lists it as "Downloads". Show "Downloads" for the default destination while keeping the real `Download/` path for storage, and update ActionsTest's destination assertion. |
| FN-21 | open | medium | small | Users must leave the app and search the Files app to find recordings. Add an "Open folder" action: open the system Downloads view for the default folder and the chosen tree document for a custom folder, with a visible notice when no app can open it. Add a test that intercepts both intents. |
| FN-22 | open | low | small | The current folder path sits in the record card, away from the Change folder button under Recording folder. Show the path next to that button as well so the setting and its value are together, and keep the card line for visibility. |
| FN-23 | open | low | small | The Record/Stop button places its icon at the start edge, so icon and label are not centred as a group. Centre them together and check both states in light and dark themes. |
| FN-24 | open | medium | medium | The UI has not been reviewed against platform or usability guidelines. Audit the main screen against Material 3, Android accessibility (48dp touch targets, TalkBack labels and order), WCAG 2.2 AA contrast and text scaling, Nielsen's 10 heuristics and Laws of UX. Record each finding with the rule it breaks as its own TODO item. |
| FN-25 | open | medium | medium | The 1 s microphone buffer and audio priority reduce overruns, but a dropped block would still be saved silently. Compare `AudioRecord.getTimestamp` frame positions with the frames read, and tell the user when a take has gaps. Verify by stalling the capture thread in a test. |

## Other items

| id | status | severity | effort | description |
|---|---|---|---|---|
