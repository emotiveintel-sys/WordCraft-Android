# WordCraft — Native Android Word (.docx) Viewer & Editor

A lightweight, MS Word-style native Android application built with Kotlin and Material 3 for viewing, editing, formatting, adding movable/resizable CV & resume photos, and saving real `.docx` documents directly on your device.

## Features
- **Movable & Resizable Photos (CV & Resume Ready)**:
  - Insert photos directly from your gallery while editing (`+ Photo` icon on the ribbon or drawer).
  - Drag anywhere on the page to freely position your photo.
  - Drag any of the 8 MS Word-style handles (4 proportional corners + 4 edge stretch handles) to resize smoothly.
  - Switch between **Rectangle** and **Circular** portrait crop, bring to front, duplicate, or delete.
  - Photos save inside the `.docx` file as OOXML anchored images (`word/media/` + `<wp:anchor>`) and export into PDF!
- **View & Edit `.docx` Files**: Pure Kotlin OOXML parser & writer (zero heavy dependencies, clean Microsoft Word / Google Docs compatibility).
- **MS Word-Style UI**: Classic Word Blue top toolbar, Print Layout & Mobile View modes, Dark Canvas toggle, Read-Only vs Edit Mode, and starter templates (Blank, Modern Resume, Formal Letter, Study Notes).
- **Rich Formatting Ribbon & Drawer**:
  - Bold, Italic, Underline, Strikethrough, Clear Formatting
  - Font Family (Calibri/Sans, Georgia/Serif, Consolas/Mono) & Font Size (8–48 pt)
  - MS Word Quick Styles (Normal, Title, Heading 1, Heading 2, Quote)
  - Text Color & Highlight Color Palettes
  - Paragraph Alignment (Left, Center, Right), Bullet & Numbered Lists, Indentation
  - Insert Date, Task Checkbox (`☐`), and Divider Line
- **Auto-Build APK**: Includes `.github/workflows/build-apk.yml` to automatically compile a ready-to-install Debug APK on GitHub Actions.
