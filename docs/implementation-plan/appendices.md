# Appendices

## A: Spec-to-Step Mapping

| Spec | Feature | Steps |
|------|---------|-------|
| 001 | Auth & Sessions | 1.1, 1.2, 1.3, 1.4, 1.5 |
| 002 | File & Folder Management | 2.1, 2.2, 2.3, 2.4, 4.5, 4.6 |
| 003 | Upload & Download | 4.1, 4.2, 4.3, 4.4 |
| 004 | File Preview | 5.5, 5.6 |
| 005 | File Versioning | 5.1, 5.3 |
| 006 | Multi-Device Sync (SSE) | 3.1, 3.2, 3.3 |
| 007 | Conflict Resolution | 5.2, 5.4 |
| 008 | Offline Access | 2.1, 2.2 (woven) |
| 009 | Storage Management | 6.2 |
| 010 | Camera Access | 4.7 |
| 011 | User Settings | 6.1 |
| 012 | Device Compatibility | 6.3 |
| 013 | Performance | 6.4 |
| 014 | Reliability | 4.2, 4.3 (woven) |
| 015 | Security | 0.3 (woven) |
| 016 | Data Durability | 5.1, 5.2, 6.2 (woven) |

## B: Backend API Coverage

| API Section | Endpoints | First Used In |
|-------------|-----------|---------------|
| Authentication (`/auth/*`) | 6 | Step 1.1 |
| Account (`/account`) | 2 | Step 1.1 + 6.1 |
| Items (`/items/*`) | 12 | Step 2.1 (full CRUD) + 4.5 (batch) |
| Upload Flow (`/uploads/*`) | 5 | Step 4.1 |
| SSE Events (`/sync/*`) | 2 | Step 3.1 |
| Version Management (`/content-items/*/versions/*`) | 7 | Step 5.1 |
| Search (`/search`) | 1 | Step 2.1 |
| Storage (`/storage/usage`) | 1 | Step 2.1 + 6.2 |
| **Total** | **36** | |

## C: Platform-Specific Work Inventory

| Feature | Android `actual` | iOS `actual` | Step |
|---------|-----------------|--------------|------|
| Token storage | Android Keystore (AES-256-CBC) | Keychain Services | 1.2 |
| File encryption | Keystore AES + FileOutputStream | Keychain AES + CryptoKit | 0.3 |
| DB encryption | SQLCipher | SQLCipher | 0.4 |
| Network monitor | ConnectivityManager + NetworkCallback | NWPathMonitor | 0.4 |
| Backup exclusion | `allowBackup=false` | NSURLIsExcludedFromBackupKey | 0.3 |
| SSE connection | OkHttp EventSource / Ktor SSE | URLSession EventSource | 3.2 |
| Background upload | WorkManager + ForegroundService | BGTaskScheduler + URLSession | 4.3 |
| Upload notification | NotificationCompat | UNUserNotificationCenter | 4.3 |
| Camera | CameraX | AVFoundation / AVCaptureSession | 4.7 |
| PDF render | PdfRenderer | PDFKit | 5.5 |
| Video/Audio | ExoPlayer | AVKit / AVPlayer | 5.6 |
| Device storage | StatFs | FileManager attributes | 6.2 |
| File share/export | ACTION_SEND + Intent.createChooser | UIActivityViewController | 4.6 |
| Adaptive layout | WindowSizeClass, NavigationRail | iPad idiom checks | 6.3 |
