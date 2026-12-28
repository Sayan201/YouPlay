# YouPlay Android APK Builds

This directory contains versioned Android APK builds organized into two distinct environments:

### 1. Production Builds (`prod/`)
- **Package Name (`applicationId`)**: `com.music.youplay`
- **Target Audience**: Official GitHub Releases and general public users.
- **Collision Protection**: Fully isolated namespace and authority; installs safely alongside ChordPlay and BitChord with zero conflicts.

### 2. Development Builds (`dev/`)
- **Package Name (`applicationId`)**: `com.music.youplay.dev`
- **Target Audience**: Developer testing and preview builds.
- **Purpose**: Can be installed side-by-side on the exact same phone alongside the Production build without overwriting your daily music player.

