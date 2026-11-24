# TODO

## Open items

| id | status | severity | effort | description |
|---|---|---|---|---|
| FN-10 | open | low | small | RecorderActivity always displays Music/Fieldnote for the latest clip even after a file manager moves it. Show MediaStore’s current directory and test a move. |
| FN-11 | open | low | small | ProfilePicker.show ties its open dialog to a single activity. Preserve the picker across recreation and release the previous window. |
| FN-12 | open | low | small | RecentClips requests every published recording owned by the app although its screen displays one. Bound the MediaStore result to the newest row and verify on Android 10 and 16. |
| FN-13 | open | low | small | Destination.publish returns the requested filename even if MediaStore selected another name. Return the published item’s identity and keep display metadata authoritative in the library. |
| FN-14 | open | medium | small | RecentClips lets a missing-volume provider exception escape its loader. Treat a detached volume as unavailable and verify querying again when storage returns. |
| FN-15 | open | low | small | PermissionFlowTest and the moved-folder regression assume the Last recording card fits on screen. On the landscape RugKing the save succeeds below the fold. Wait for publication, scroll to the card, and retain cleanup on assertion failure. |

## Other items

| id | status | severity | effort | description |
|---|---|---|---|---|
| FN-2 | blocked | medium | small | The updated app is installed on the RugKing Pad 2 Pro. Its secure lock screen prevents starting a take from a visible activity. Once unlocked, verify microphone capture while browsing, notification Stop, saving and playback on the tablet. |
