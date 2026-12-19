# Review verification

Tested on 13 December 2026 using Playwright 1.65.0 and Chromium 160.0.8195.19 on macOS. The browser used 100% zoom. The [artifact inventory](checks/artifacts.json) records file sizes, hashes and counts. Its timestamps cover the final desktop and file inventory pass.

| Check | Observed result |
| --- | --- |
| [Layout checks](checks/layout.cjs) | All 74 screens and states rendered at 320 × 640, 360 × 740 and 402 × 874 in light mode, plus 402 × 874 in dark mode. No missing titles, detected horizontal text clipping or external requests in 296 offline checks. |
| Keyboard and motion | Enter opened the month selector. Escape dismissed it and returned focus to the originating button. The reduced-motion case had no running animations. All four configurations passed. |
| [Fictional household](checks/journeys.cjs) | Verified amount masking, sample scan, manual expense entry, removal, new and linked payments, search, filtering, forecast change, dark mode, view-only controls, empty month and reload reset. |
| Desktop review | The 1300 × 950 screen selector listed 74 frames. Choosing FinVision and adjusting the monthly deposit opened the deposit screen. |
| [Movie](FinBuddy-Android.mp4) | H.264, 1080 × 2160, 60 fps, 4,380 frames, 73 seconds, eight chapter markers and an optional English text track. The complete video decoded successfully. Sampled frames were visually inspected. |

The first cut exported at 480 × 960. The final render uses a higher capture scale. An earlier keyboard check found lost focus after dismissing the month sheet. The final verification includes a focus assertion.

These checks cover browser design frames. They do not establish native Android performance, actual camera recognition, account access, network behaviour or successful database writes. A 60 fps design render is a motion reference. Timing on a physical device remains unmeasured.

## Reproducing the checks

Run from the project folder. The review HTML already includes its fonts and assets. Rebuilding needs Node.js. The tests and capture scripts need Playwright and Chromium. Set `CHROMIUM_EXECUTABLE_PATH` to select a local browser. Rendering needs an FFmpeg binary with H.264 encoding, supplied through `FFMPEG` or the Node FFmpeg installer package.

```sh
node design/source/build.cjs
node design/checks/layout.cjs
node design/checks/journeys.cjs
node design/source/film.cjs --check
```

The optional render commands below write a new video to a temporary folder. The first pass records the interactive frames. The second adds the chapter list and switchable captions.

```sh
render_dir="$(mktemp -d)"
node design/source/film.cjs "$render_dir/frames.mp4"
"${FFMPEG:-ffmpeg}" -i "$render_dir/frames.mp4" \
  -f ffmetadata -i design/source/chapters.txt -i design/source/guide.vtt \
  -map 0:v:0 -map 2:s:0 -map_metadata 1 -map_chapters 1 \
  -c:v copy -c:s mov_text -metadata:s:s:0 language=eng \
  -disposition:s:0 0 -movflags +faststart "$render_dir/FinBuddy-Android.mp4"
```
