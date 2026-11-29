# AndroidClaw Phone Control Implementation Plan

## Fix 1: Chat "nothing happening" bug

The chat screen likely has a navigation/routing issue - the chat tab click probably isn't
navigating to the session view. Need to check ChatScreen.kt nav state.

## Feature: Phone Control via AccessibilityService + Floating Overlay

### Architecture Overview

```
User speaks in floating bubble
         ↓
  NvidiaNimProvider (tool calling)
         ↓
  Tool: open_app / tap / type / scroll / read_screen
         ↓
  AndroidClawAccessibilityService
         ↓
  Phone UI controlled autonomously
```

### Components to Build

1. AndroidClawAccessibilityService.kt
   - Extends AccessibilityService
   - Reads screen content (AccessibilityNodeInfo tree)
   - Taps elements by text/description/bounds
   - Types text into fields
   - Scrolls lists
   - Launches apps by package name
   - Goes back / home / recents

2. FloatingChatService.kt  
   - Foreground Service with WindowManager overlay
   - Floating bubble (collapsed) → chat panel (expanded)
   - Stays on top of ALL other apps (TYPE_APPLICATION_OVERLAY)
   - Minimizable, draggable

3. PhoneControlTools.kt
   - open_app(package_name / app_name)
   - tap_element(text / content_description)
   - type_text(text)
   - scroll(direction)
   - go_back()
   - go_home()
   - read_screen() → returns visible UI tree as text
   - take_screenshot() → for visual context

4. Permissions in AndroidManifest.xml
   - SYSTEM_ALERT_WINDOW (floating overlay)
   - BIND_ACCESSIBILITY_SERVICE
   - FOREGROUND_SERVICE
   - FOREGROUND_SERVICE_SPECIAL_USE

### User Flow
1. Tap floating bubble → chat panel opens
2. Type "Open YouTube and search for cats"
3. AI calls: open_app("youtube") → AccessibilityService launches YouTube
4. AI calls: read_screen() → sees YouTube search bar
5. AI calls: tap_element("Search YouTube") → focuses search
6. AI calls: type_text("cats") → types in search bar
7. AI calls: tap_element("Search") → executes search
8. Chat panel shows: "Done! Searching for cats on YouTube."
