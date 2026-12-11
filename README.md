# ATOMIK Keyboard for Android

A hexagonal, stroke-capable Android keyboard using the IBM **ATOMIK** layout
(Alphabetically Tuned and Optimized Mobile Interface Keyboard), modeled on the
skin shipped with [myKbd](https://palmdb.net/app/mykbd) for the Palm T3/T5/TX/LifeDrive.

```
 {}  B   K   D   G   .   ,   ?   !   7   8   9
~  ⇥   C   A   N   I   M   Q   ⌫   4   5   6   $
 ()  F   L   E  [␣]  S   Y   X   ⏎   1   2   3
\  []  J   H   T   O   P   V   '  +-   0  */   =
caps ✎   ⟳   ⇧   R   U   W   Z   "  ;:  &%  <>
  ▾  ⌨   ←   →   ↑   ↓   `   @   #   ^   |   _   ⚙
```

That full layout is used on screens at least 600dp wide (tablets, and phones in
landscape); a setting turns this off. On narrower screens 13 columns make the keys too
small, so a compact layout keeps every letter in the same place but moves the
number pad and less common symbols to a `123` layer (9.5 keys wide):

```
 123  B   K   D   G   .   ,   ?   !          abc  {}   ~   `   7   8   9   $   ^
    ⇥   C   A   N   I   M   Q   ⌫  ;:           ⇥  []   \   4   5   6   #   ⌫   |
 ()   F   L   E  [␣]  S   Y   X   ⏎          ()  <>  &%   _   1   2   3   ⏎   @
    []  J   H   T   O   P   V   '  +-          '"  ;:   =  +-   0  */   .   ,   ?
caps  ✎   ⟳   ⇧   R   U   W   Z   "           ▾   ⌨   ←   →  [␣]  ⟳   !   ↑   ↓
    ▾   ⌨   ←   →   ↑   ↓   @   #   ⚙
```

ATOMIK places frequent letter pairs next to each other, so common words like
*the*, *and*, *in*, *is* and *to* are chains of touching keys.

## Typing

Keys are always drawn as regular hexagons. When the keyboard would be too tall
(it is limited to half the screen), or when **Keyboard size** is turned down, it
shrinks and is centered rather than being squashed to fill the width.


- **Tap** keys one at a time, as in myKbd. Suggestions appear while you type.
- **Stroke** a whole word: put your finger on its first letter and slide through
  the rest. The decoder treats the ends of the stroke, sharp turns and short
  pauses as letters you meant, and the keys you only slide over as possible
  letters. It then picks the best dictionary word. Alternatives appear in the
  strip above the keyboard; tap one to replace the word. Backspace right after a
  stroke deletes the whole word.
- Split keys (`+ -`, `; :` …) give the first symbol in the upper-left half and the
  second in the lower-right half.

| Key | Action |
| --- | --- |
| `⟳` | Cycle the previous character through accents (e → è é ê ë ē) |
| `✎` | Toggle stroke decoding. When off, a stroke types every letter it crosses (myKbd behaviour) |
| `⇧` / `caps` | Shift / caps lock |
| `⌨` | Switch to the next input method |
| `▾` | Hide the keyboard |
| `⚙` | Settings |

Learned words are stored on the device in `user_words.tsv`. Password, email and
URL fields never use the dictionary and nothing typed in them is learned.

## How the decoder works

`StrokeDecoder` follows the SHARK² approach from Zhai and Kristensson's
word-gesture keyboard research:

1. The stroke is resampled and analyzed for anchors (start, end, corners,
   pauses) in `StrokeAnalyzer`.
2. Candidate words come from dictionary buckets keyed by the letters near the
   start and end of the stroke. They are pruned so that every letter of the word
   is close to the path.
3. Each candidate's ideal path (a polyline through its key centers) is compared
   with the stroke by location, normalized shape, endpoint distance, and whether
   the stroke's corners and pauses fall on the word's letters. A word-frequency
   prior is added at the end.

All geometry is in layout units (adjacent key centers are 1 unit apart), so the
decoder is independent of screen size and can be tested on the JVM.

## Building

Requirements: JDK 17 and the Android SDK (platform 36).

```sh
./gradlew testDebugUnitTest   # layout + decoder tests (simulated strokes)
./gradlew assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Then open **ATOMIK Keyboard**, enable it, and switch to it.

`ATOMIK_TUNE=1 ./gradlew testDebugUnitTest -i` runs a sweep over decoder weights
and reports top-1/top-4 accuracy on simulated strokes.

The dictionary (`app/src/main/assets/en_words.tsv`) is regenerated with
`tools/build_dictionary.py`.

## License

The code is licensed under the [Apache License 2.0](LICENSE). The bundled word
list (`app/src/main/assets/en_words.tsv`) is derived from FrequencyWords and
remains under CC-BY-SA-4.0.

## Credits

- ATOMIK layout: Shumin Zhai, Michael Hunter and Barton A. Smith, IBM Almaden
  Research Center, "Performance Optimization of Virtual Keyboards" (2002).
- myKbd for Palm OS, whose hex skin this layout reproduces.
- Word list derived from [hermitdave/FrequencyWords](https://github.com/hermitdave/FrequencyWords)
  (OpenSubtitles 2018), licensed CC-BY-SA-4.0.
