# TODO

## Open items

| id | status | severity | effort | description |
|---|---|---|---|---|
| FN-17 | open | low | medium | Pump drives MediaCodec synchronously. Each dequeue, queue and release call waits on the codec thread, about 5 per encoded frame. On the RugKing a 60 s AAC 128 kbps take still causes 271 capture-thread context switches per second, although timer wake-ups are down to about 20. Move the encoder to callback mode, keep the frame-count timestamps and 5-minute segments, and compare context switches and CPU against 271/s and 7.9% before merging. Worth doing only if battery life on long takes matters. |

## Other items

| id | status | severity | effort | description |
|---|---|---|---|---|
