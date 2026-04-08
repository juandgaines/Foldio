# 13. Performance

## 13.1 Overview

**Problem statement**
An app that scrolls smoothly and responds instantly feels well-built. One that stutters, loads slowly, or freezes the UI during routine operations does not — regardless of how correct the underlying behavior is. Performance is something users feel before they can articulate it.

**Goals**
- Smooth, jank-free browsing and scrolling on mid-range and above devices
- Instantaneous search results
- Non-blocking UI during all heavy operations

**Out of scope**
- Performance optimization for low-end devices below mid-range
- GPU-accelerated image processing

---

## 13.2 Behavioral Requirements

> **Why this matters:** Performance problems are among the hardest bugs to attribute — a jank during scrolling could come from thumbnail loading, layout measurement, disk reads, or a coroutine dispatched to the wrong thread. Meeting this bar requires getting those decisions right throughout the build, not patching them at the end.

- Browsing and scrolling through file and folder lists must feel smooth and jank-free on mid-range and above devices
- Search results must feel instantaneous — the user must not perceive a meaningful delay between typing and results appearing
- Image thumbnails must load smoothly without noticeable pop-in or layout shift during browsing
- All processing that could cause delay must happen in the background — the user interface must remain responsive and interactive at all times, regardless of what is happening behind the scenes

---

## 13.3 Acceptance Checklist

**Scrolling**
- [ ] Scrolling through a folder with 100+ items produces no perceptible dropped frames or stuttering on a mid-range device

**Search**
- [ ] Results appear as the user types with no perceptible delay between keystrokes and the list updating

**Thumbnails**
- [ ] A placeholder is shown immediately for each item in grid view while its thumbnail loads
- [ ] Thumbnails replace their placeholders without causing layout shift

**Background operations**
- [ ] The UI remains fully responsive while an upload is actively in progress — no freeze or lag during navigation

**Pagination**
- [ ] The first page of a large folder is displayed immediately on open
- [ ] Scrolling to the bottom of the first page loads the next page and appends it to the list seamlessly
- [ ] The user never sees a blank list while waiting for a page to load

---

---

---
