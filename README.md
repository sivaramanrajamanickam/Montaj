# Montaj

An Android app that turns the photos and videos on your phone into a 16:9 landscape montage video, with music, transitions and captions. It has an optional Claude assistant that can run the whole edit for you.

## Features

- **Pick media** with the system photo picker, or use **Auto select** to grab a spread of your photos and videos from the last 7, 30 or 90 days.
- **Styles (templates):** Cinematic, Fast Cuts, Flash Beat, Memories, Vlog and Cartoon Fun. Each one sets pacing, transitions, zoom and text styles. Templates are JSON files in `app/src/main/assets/templates/`, so new ones can be added without code changes. The app also loads extra templates from its `files/templates/` folder.
- **Dynamic styles:** each style mixes several transitions and varies shot lengths in a rhythm, so no two cuts feel the same. **Remix** re-rolls the mix for a fresh edit in the same style.
- **Frames:** rounded, polaroid, film strip, neon or comic frames around the video, or **Mix** to change the frame from clip to clip.
- **Transitions:** cut, fade, flash, zoom punch, whip pan, slide up, shake, spin, plus cartoon ones: circle, heart and star wipes and comic "POW!" pops. Pick one per cut by tapping the icon between clips, set them all at once, or tap **Auto transitions**.
- **Clip timing:** tap a clip to change how long it stays on screen, move it or remove it. You can also shuffle the clips.
- **Music:** upload your own audio file, or search free Creative Commons music (via [Openverse](https://openverse.org)). Set the volume and the song's start point, and choose whether to keep the videos' own sound. The app shows the credit line when a track needs one.
- **Timeline:** the whole video laid out like a pro editor, with a filmstrip of every clip, the transition on every cut, a text track and a music track. Drag to scrub, zoom buttons, tap anything to edit it.
- **Text and captions:** pause anywhere and tap **Add text here**. Choose the font, colour, size, outline, shadow, background box and position, with a live preview. You can also add an opening title.
- **Auto subtitles:** speech in your videos becomes subtitles on the phone itself, using the open-source [Vosk](https://alphacephei.com/vosk/) recognizer. A one-time 40 MB model download is needed. Subtitles can be edited line by line, saved as a `.srt` file, or imported from your own `.srt`/`.vtt` file.
- **Export:** a 1080p H.264 MP4 is saved to `Movies/Montaj`, ready to share.
- **Undo** for every big change.

## Claude assistant (optional)

Open **Settings**, paste your own Anthropic API key and turn on the assistant. An **Ask Claude** button then appears. Claude has full control of the editor through tools: auto-select media, remove or reorder clips, trim timing, switch styles, set transitions, search for and pick music, set volume, write and style captions, generate subtitles and export. You can ask things like "make a complete montage from my last trip", "find calm piano music" or "make it about 30 seconds". **Undo changes** reverts everything Claude did in its last run.

- The key is encrypted with the Android Keystore and stays on the phone. It is never part of this repository.
- Usage is billed to your own Anthropic account. Claude Opus 5.5 is the default. Claude Sonnet 5.5 is a faster, cheaper option.
- By default Claude sees small thumbnails of your clips so it can judge your best shots. You can turn this off in Settings.

## Build

Requirements: Android Studio (recent stable), JDK 17 and Android SDK 36. The app needs Android 10 (API 29) or newer.

```
git clone https://github.com/sivaramanrajamanickam/montaj
```

Open the folder in Android Studio, let Gradle sync, then run the `app` configuration on a device. Export and preview use hardware video encoding, so a real phone works better than an emulator.

## Tech

Kotlin, Jetpack Compose (Material 3), Media3 Transformer and CompositionPlayer for rendering and preview, Media3 effects for the zoom, transitions and text overlays, Vosk for on-device speech recognition, and the Anthropic Java SDK for the assistant.

## Roadmap

- Google Drive import
- Beat detection, so cuts land on the music
- More templates, including downloadable template packs
- Filters and color grading
