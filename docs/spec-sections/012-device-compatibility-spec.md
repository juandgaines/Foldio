# 12. Device Compatibility

## 12.1 Overview

**Problem statement**
Android runs on an enormous range of devices — compact phones, large phones, foldables, and tablets with widely varying screen sizes and aspect ratios. An app that works perfectly on one form factor but breaks on another excludes real users and signals an incomplete product.

**Goals**
- Support portrait and landscape orientations on all screens without content loss
- Adapt layouts to phone and tablet form factors making effective use of available space

**Out of scope**
- Wear OS or TV targets
- Desktop/ChromeOS-specific layouts

---

## 12.2 Behavioral Requirements

> **Why this matters:** Android users access their files on phones in portrait, phones in landscape, and tablets of varying sizes. A layout that works on one and breaks on another is a bug, not a design decision.

- The app must be compatible with mobile phones and tablets, adapting its layout to make effective use of the available screen space
- All functionality must remain accessible in both portrait and landscape orientations without content loss or broken layouts
- Interactive elements — buttons, inputs, touch targets — must remain reachable and not be obscured in any supported orientation or form factor

---

## 12.3 Acceptance Checklist

**Phone — portrait and landscape**
- [ ] All screens display correctly on a compact phone in portrait orientation — no content is clipped, hidden, or overflowing
- [ ] All screens adapt correctly on a compact phone in landscape orientation — no content is cut off and all interactive elements remain reachable
- [ ] All interactive elements are tappable in both orientations

**Rotation**
- [ ] Rotating the device while viewing a folder displays the same folder contents in the new orientation
- [ ] No navigation state is lost on rotation
- [ ] No data reload is triggered by rotation alone

**Tablet**
- [ ] On a tablet in landscape orientation, the layout makes meaningful use of the wider screen rather than stretching phone-sized content
- [ ] Navigation uses a rail rather than a bottom bar on wide screens (NavigationRail, not a drawer — ADR-008)
- [ ] ~~Selecting a file on a large tablet opens the preview in a right-hand pane alongside the file browser~~ _(⚠ not implemented — the two-pane adaptive container exists, but the right-hand preview pane is not built. Also note in-app preview is delegated to "Open with" entirely, spec 004. Reconciliation decision pending: build the detail pane, or drop this item.)_
- [ ] ~~The user does not need to navigate back to return to the file list from the preview pane~~ _(⚠ depends on the preview pane above — not implemented.)_

---

---

---
