# WordCraft — Native Android Word (.docx) Viewer & Editor

A lightweight, MS Word-style native Android application built with Kotlin and Material 3 for viewing, editing, formatting, and saving real `.docx` documents directly on your device.

## Features
- **View & Edit `.docx` Files**: Pure Kotlin OOXML parser & writer (zero heavy dependencies, clean Microsoft Word / Google Docs compatibility).
- **MS Word-Style UI**: Classic Word Blue top toolbar, Print Layout & Mobile View modes, Dark Canvas toggle, Read-Only vs Edit Mode, and starter templates (Blank, Resume, Formal Letter, Study Notes).
- **Rich Formatting Ribbon & Drawer**:
  - Bold, Italic, Underline, Strikethrough, Clear Formatting
  - Font Family (Calibri/Sans, Georgia/Serif, Consolas/Mono) & Font Size (8–48 pt)
  - MS Word Quick Styles (Normal, Title, Heading 1, Heading 2, Quote)
  - Text Color & Highlight Color Palettes
  - Paragraph Alignment (Left, Center, Right), Bullet & Numbered Lists, Indentation
  - Insert Date, Task Checkbox (`☐`), and Divider Line
- **Productivity Tools**: Undo/Redo history, Find & Replace, live Word & Character Count, Save / Save As `.docx`, Export `.txt`, and Export/Print as PDF.
- **Auto-Build APK**: Includes `.github/workflows/build-apk.yml` to automatically compile a ready-to-install Debug APK on GitHub Actions.
