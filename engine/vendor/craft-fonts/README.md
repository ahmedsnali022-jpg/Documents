# craft-fonts (vendored)

The font input PdfCraft's build reads (`CRAFT_FONTS_DIR`), kept in the repo so FileBox builds with
Arabic text working offline. Amiri is under the SIL Open Font License 1.1 (`OFL.txt`).

CI sets `CRAFT_FONTS_DIR=engine/vendor/craft-fonts`, and the fonts crate's `build.rs` embeds every
face the manifest lists into the engine, so the APK carries them.
