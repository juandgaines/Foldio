# Appendices

## A: Spec-to-Step Mapping

| Spec | Feature | Steps |
|------|---------|-------|
| 001 | Auth & Sessions | 1.1, 1.2, 1.3, 1.4, 1.5 |
| 002 | File & Folder Management | 2.3, 2.4, 2.5, 3.5, 3.6 |
| 003 | Upload & Download | 3.1, 3.2, 3.3, 3.4 |
| 004 | File Preview | 4.5, 4.6 |
| 005 | File Versioning | 4.1, 4.3 |
| 006 | Multi-Device Sync (SSE) | 2.1, 2.2, 2.6 |
| 007 | Conflict Resolution | 4.2, 4.4 |
| 008 | Offline Access | 2.3, 2.4 (woven) |
| 009 | Storage Management | 5.2 |
| 010 | Camera Access | 3.7 |
| 011 | User Settings | 5.1 |
| 012 | Device Compatibility | 5.3 |
| 013 | Performance | 5.4 |
| 014 | Reliability | 3.2, 3.3 (woven) |
| 015 | Security | 0.3 (woven) |
| 016 | Data Durability | 4.1, 4.2, 5.2 (woven) |

## B: Backend API Coverage

| API Section | Endpoints | First Used In |
|-------------|-----------|---------------|
| Authentication (`/auth/*`) | 6 | Step 1.1 |
| Account (`/account`) | 2 | Step 1.1 + 5.1 |
| Items (`/items/*`) | 12 | Step 2.3 + 3.5 |
| Upload Flow (`/uploads/*`) | 5 | Step 3.1 |
| SSE Events (`/sync/*`) | 2 | Step 2.1 |
| Version Management (`/content-items/*/versions/*`) | 7 | Step 4.1 |
| Search (`/search`) | 1 | Step 2.3 |
| Storage (`/storage/usage`) | 1 | Step 2.4 + 5.2 |
| **Total** | **36** | |

## C: Platform-Specific Work Inventory

| Feature | Android `actual` | iOS `actual` | Step |
|---------|-----------------|--------------|------|
| Token storage | Android Keystore (AES-256-CBC) | Keychain Services | 1.2 |
| File encryption | Keystore AES + FileOutputStream | Keychain AES + CryptoKit | 0.3 |
| DB encryption | SQLCipher | SQLCipher | 0.4 |
| Network monitor | ConnectivityManager + NetworkCallback | NWPathMonitor | 0.4 |
| Backup exclusion | `allowBackup=false` | NSURLIsExcludedFromBackupKey | 0.3 |
| SSE connection | OkHttp EventSource / Ktor SSE | URLSession EventSource | 2.2 |
| Background upload | WorkManager + ForegroundService | BGTaskScheduler + URLSession | 3.3 |
| Upload notification | NotificationCompat | UNUserNotificationCenter | 3.3 |
| Camera | CameraX | AVFoundation / AVCaptureSession | 3.7 |
| PDF render | PdfRenderer | PDFKit | 4.5 |
| Video/Audio | ExoPlayer | AVKit / AVPlayer | 4.6 |
| Device storage | StatFs | FileManager attributes | 5.2 |
| File share/export | ACTION_SEND + Intent.createChooser | UIActivityViewController | 3.5 |
| Adaptive layout | WindowSizeClass, NavigationRail | iPad idiom checks | 5.3 |
