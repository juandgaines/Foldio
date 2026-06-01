# Zero-Knowledge Authentication & Per-Chunk Encryption — Library Edition (v5)

A walk-through of foldio's authentication system **and** per-chunk file encryption, told as a story about a researcher who keeps sealed manuscripts at a library with a librarian, a special-collections drawer, and a private study room.

> **About this version.** v5 (2026-05-07) supersedes v4 (which was lost). Sections 10 and 11 record the original architectural choice: a single `masterKey` + HKDF-derived per-chunk nonces, chosen over per-file DEKs. **As of 2026-06-01, that choice has been revised** — see [§14 "The per-version DEK pivot"](#14-the-per-version-dek-pivot). The shift is driven by the need to support **server-side restore** and **server-side copy** under zero-knowledge, which the §11 Option-B design cannot do safely. §11 is preserved as design-history (this guide is a trail, not just a snapshot); §14 is the current architecture and reflects spec 019 / ADR-023.

---

## Table of contents

1. [The setting](#1-the-setting)
2. [Mapping — story to code](#2-mapping)
3. [The wrap layer in one sentence](#3-the-wrap-layer)
4. [Vocabulary](#4-vocabulary)
5. [Trust boundary](#5-trust-boundary)
6. [Day One — joining the library (registration)](#6-day-one)
7. [Day Two — visiting the library to read (login)](#7-day-two)
8. [Token lifecycle — the day-pass and the membership card](#8-token-lifecycle)
9. [Password change — re-sealing the lockbox](#9-password-change)
10. [Chunked encryption — how each manuscript is sealed page by page](#10-chunked-encryption) ✨ NEW
11. [The decision — single manuscript key vs personal keys per file](#11-the-decision) ✨ NEW
12. [Field reference card](#12-field-reference)
13. [Notes on storage and Android architecture](#13-android-notes)

---

## 1. The setting

Picture a small library. Not a giant public one — a quiet specialty library where each member has their own **private study room**. You're a member. You write personal things, and you want a safe place to keep them. The library is happy to store your work, but you don't want the librarian (or anyone behind the counter) to actually read it. That's the whole problem this system solves.

Here is the library, in one picture:

<svg viewBox="0 0 800 460" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em 0">
  <title>The library — three stations</title>
  <rect x="20" y="20" width="760" height="420" rx="14" fill="#fafafa" stroke="#999" stroke-width="2"/>
  <text x="400" y="42" text-anchor="middle" font-size="13" font-weight="700" fill="#555" font-family="sans-serif">THE LIBRARY</text>
  <rect x="60" y="80" width="320" height="160" rx="10" fill="#fff5ed" stroke="#f0d4b8" stroke-width="2"/>
  <text x="220" y="104" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">FRONT DESK (public)</text>
  <text x="220" y="124" text-anchor="middle" font-size="10" fill="#777" font-family="sans-serif">where you and the librarian talk</text>
  <circle cx="220" cy="160" r="16" fill="#fff" stroke="#1f1f1f" stroke-width="1.5"/>
  <path d="M 200 200 Q 220 184 240 200 L 240 220 L 200 220 Z" fill="#fff" stroke="#1f1f1f" stroke-width="1.5"/>
  <text x="220" y="234" text-anchor="middle" font-size="10" fill="#555" font-family="sans-serif">librarian (server)</text>
  <line x1="80" y1="252" x2="360" y2="252" stroke="#a55" stroke-width="3"/>
  <text x="220" y="270" text-anchor="middle" font-size="10" fill="#a55" font-style="italic" font-family="sans-serif">the counter — what crosses here is what the library "sees"</text>
  <rect x="420" y="80" width="320" height="160" rx="10" fill="#eef7ee" stroke="#bcd9bc" stroke-width="2"/>
  <text x="580" y="104" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">SPECIAL-COLLECTIONS DRAWER</text>
  <text x="580" y="124" text-anchor="middle" font-size="10" fill="#777" font-family="sans-serif">locked storage behind the desk</text>
  <g font-family="sans-serif">
    <rect x="450" y="148" width="120" height="32" rx="4" fill="#fff" stroke="#888"/>
    <text x="510" y="170" text-anchor="middle" font-size="10" fill="#555">your key lockbox</text>
    <rect x="450" y="190" width="120" height="32" rx="4" fill="#fff" stroke="#888"/>
    <text x="510" y="212" text-anchor="middle" font-size="10" fill="#555">your sealed manuscripts</text>
  </g>
  <rect x="60" y="280" width="680" height="140" rx="10" fill="#f0f4ff" stroke="#cbd5f0" stroke-width="2"/>
  <text x="400" y="304" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">PRIVATE STUDY ROOM (yours — librarian cannot enter)</text>
  <text x="400" y="322" text-anchor="middle" font-size="10" fill="#777" font-family="sans-serif">this is your Android phone — where you actually read and write</text>
  <g transform="translate(140, 340)">
    <circle cx="0" cy="0" r="14" fill="#fff" stroke="#1f1f1f" stroke-width="1.5"/>
    <path d="M -18 36 Q 0 22 18 36 L 18 56 L -18 56 Z" fill="#fff" stroke="#1f1f1f" stroke-width="1.5"/>
    <text x="0" y="76" text-anchor="middle" font-size="10" fill="#555" font-family="sans-serif">you (the Android app)</text>
  </g>
  <g font-family="sans-serif">
    <rect x="240" y="350" width="200" height="50" rx="4" fill="#fff" stroke="#999"/>
    <text x="340" y="368" text-anchor="middle" font-size="10" font-weight="700" fill="#1f1f1f">your writing desk</text>
    <text x="340" y="384" text-anchor="middle" font-size="9" fill="#777">password, combination, manuscript key</text>
    <text x="340" y="396" text-anchor="middle" font-size="9" fill="#777">— all live here, briefly, in private</text>
  </g>
  <g font-family="sans-serif">
    <rect x="480" y="350" width="200" height="50" rx="4" fill="#fff" stroke="#999"/>
    <text x="580" y="368" text-anchor="middle" font-size="10" font-weight="700" fill="#1f1f1f">your home cabinet</text>
    <text x="580" y="384" text-anchor="middle" font-size="9" fill="#777">your lockbox (same as at library*),</text>
    <text x="580" y="396" text-anchor="middle" font-size="9" fill="#777">your serial number, your passes</text>
  </g>
</svg>

> **A small confession about the metaphor (the asterisk above).** The diagram shows your "lockbox" sitting in two places at once. A real, physical key lockbox is a single object — it can't really be in two places. **For the sake of this story, imagine it can.** What we're actually modeling in code is just a 60-byte piece of data, and bytes can be duplicated freely. Both copies are identical, equally locked, equally safe. The same goes for sealed manuscripts: both you and the librarian can hold copies of the same locked page. What protects the contents is **the lock, not the location**.

Three rooms, that's it. The **front desk** is where you speak with the librarian — anything that crosses the counter is something the library can see. The **special-collections drawer** behind the librarian holds your sealed materials. They can shelve and retrieve, but cannot open what's inside. And off to the side, your **private study room**: the librarian doesn't have a key.

Now the trick to keeping your work private isn't fancy. You decide, before you ever set foot in the library, that you're going to lock everything yourself. You'll need **two locks**.

### The first lock — the manuscript key

The first lock is on your work itself. **This is the lock that does the actual work** — the one that takes a readable page and scrambles it into a sealed manuscript that looks like meaningless ink to everyone except you. Right before your first visit, you commit to a single key for this job. **One key. The same one. For every page in your entire account. Forever.** You forge it once on the day you join, and you never make another. (In code this is the **`masterKey`** — 32 random bytes generated by your phone the moment you sign up, never regenerated for the lifetime of the account.)

That deal cuts both ways. **If the manuscript key is ever truly lost, every page you ever locked with it is gone for good.** The library can't help — they don't have a usable copy of the key, because if they did, they wouldn't be a zero-knowledge library. There is no "forgot my password" recovery link, no admin override, no backup the support team can fish out. As long as you remember your password and an intact key lockbox still exists somewhere (on your phone, in the librarian's drawer, anywhere), the manuscript key can be recovered. Lose both at the same time and the pages stay locked forever.

### Where do you keep the manuscript key?

The manuscript key is the single most important object in your account — lose it and your work disappears. **Where do you keep it?**

You can't memorize it: 32 random bytes, no human gets that right tomorrow. You can't leave it bare: a 32-byte key sitting unprotected is **one stranger away from being read directly** — there's no second step required to use it. You can't trust a single copy either: if the one place you stashed it gets erased, your work goes with it. You need somewhere durable, **and** something that protects the key even if the storage spot itself is compromised.

So you do what people actually do with valuable spare keys: **you put it inside a key lockbox** (`wrappedMasterKey`). The kind you mount next to your door — a small metal box with a combination dial on the front. You drop the manuscript key inside, close the lid, set the combination, lock it.

<svg viewBox="0 0 600 280" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em auto">
  <title>The key lockbox</title>
  <g font-family="sans-serif">
    <rect x="200" y="40" width="200" height="200" rx="14" fill="#fff5ed" stroke="#a55" stroke-width="2.5"/>
    <line x1="200" y1="80" x2="400" y2="80" stroke="#a55" stroke-width="1" stroke-dasharray="3 3"/>
    <text x="300" y="68" text-anchor="middle" font-size="11" fill="#777">(lid, hinged)</text>
    <rect x="262" y="74" width="76" height="11" rx="1" fill="#f4c542" stroke="#a55" stroke-width="0.8" stroke-dasharray="2 1.5"/>
    <text x="300" y="82.5" text-anchor="middle" font-size="6" font-weight="700" fill="#1f1f1f">VOID IF BROKEN</text>
    <text x="408" y="76" text-anchor="start" font-size="10" fill="#777">← tamper-evident seal</text>
    <text x="408" y="88" text-anchor="start" font-size="10" fill="#777">("GCM tag")</text>
    <circle cx="300" cy="140" r="36" fill="#fff" stroke="#1f1f1f" stroke-width="2"/>
    <circle cx="300" cy="140" r="28" fill="none" stroke="#1f1f1f" stroke-width="1"/>
    <text x="300" y="115" text-anchor="middle" font-size="8" fill="#777">0</text>
    <text x="335" y="145" text-anchor="middle" font-size="8" fill="#777">25</text>
    <text x="300" y="170" text-anchor="middle" font-size="8" fill="#777">50</text>
    <text x="265" y="145" text-anchor="middle" font-size="8" fill="#777">75</text>
    <line x1="300" y1="140" x2="300" y2="115" stroke="#1f1f1f" stroke-width="2"/>
    <text x="300" y="200" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">combination dial</text>
    <text x="300" y="215" text-anchor="middle" font-size="9" fill="#777">expects 32-byte combination</text>
    <text x="300" y="227" text-anchor="middle" font-size="9" fill="#777">("KEK")</text>
    <rect x="220" y="252" width="160" height="20" rx="3" fill="#fff" stroke="#888"/>
    <text x="300" y="266" text-anchor="middle" font-size="10" font-family="ui-monospace, monospace" fill="#555">SN: cCd3GXA-ffm1-PBFKoK</text>
    <text x="500" y="262" text-anchor="middle" font-size="10" fill="#777" font-family="sans-serif">← serial number</text>
    <text x="500" y="276" text-anchor="middle" font-size="10" fill="#777" font-family="sans-serif">("salt")</text>
  </g>
  <g transform="translate(60, 130)" font-family="sans-serif">
    <rect x="0" y="2" width="36" height="10" rx="2" fill="#1f1f1f"/>
    <circle cx="42" cy="7" r="8" fill="none" stroke="#1f1f1f" stroke-width="2"/>
    <text x="30" y="40" text-anchor="middle" font-size="11" fill="#1f1f1f" font-weight="700">manuscript key</text>
    <text x="30" y="55" text-anchor="middle" font-size="10" fill="#777">(masterKey, 32 B)</text>
    <text x="30" y="70" text-anchor="middle" font-size="9" fill="#777">— goes inside</text>
  </g>
  <text x="300" y="20" text-anchor="middle" font-size="12" font-weight="700" fill="#1f1f1f" font-family="sans-serif">Your key lockbox (wrappedMasterKey, 60 B)</text>
</svg>

The lockbox has **three visible features that matter**:

- A **combination dial** on the front (used to lock and unlock).
- A small **serial-number plate** on the side — a 16-character tag stamped onto the metal. This is **how your specific lockbox is identified**: every lockbox in the world has its own, no two are alike, and it's right there on the side for anyone to read. It's not secret; it's a label, the way a license plate identifies a car without protecting it. The librarian stores yours alongside your record so they can always hand back the right lockbox when you ask. (In code this is the **`salt`** — 16 random bytes drawn by your phone when the lockbox is first built, and from then on permanently associated with that lockbox.)
- A **tamper-evident seal** running across the seam of the lid — a thin foil strip that visibly tears if anyone pries the lid.

**What does the tamper-evident seal do?** Imagine the lockbox sits in the librarian's drawer for a week. A thief gets to it overnight, somehow forces the lid, swaps a few bytes inside, and presses the foil back down. Without something on the lockbox to catch this, you'd happily open it on your next visit and walk away with a manuscript key tampered with under your nose. The seal exists to catch that. **Once the seal is torn, the dial jams** — even if a thief somehow knew your combination, the lockbox refuses to open. (In code this is the **GCM tag** — 16 of the 60 bytes of `wrappedMasterKey` are a tamper detector. **AES-GCM** is the algorithm that does encryption + tamper detection in one step.)

This solves two problems at once. **First**, you can hand the locked lockbox to the librarian for safekeeping. They'll shelve it in your special-collections drawer. **They can hold it forever and cannot open it**, because they don't know your combination. **Second**, the lockbox is small (60 bytes), so it crosses the counter cheaply on every visit, and your phone can keep its own copy at home so you don't have to ask the library every time you start the app.

### How do you remember the combination?

The dial expects a 32-byte sequence — not human-friendly. You can't write it down: anyone who finds the paper opens your lockbox.

Here's the trick: **you don't memorize the combination. You rebuild it on demand from two ingredients you can always get hold of** — your **password** (memorized, in your head — secret) and your **lockbox's serial number** (visible on the lockbox — public; this is the **`salt`** introduced two paragraphs ago). A slow, deliberate recipe — formally the **Argon2id** key-derivation function — grinds them together for about half a second, producing a single chunk of raw key material. A fast polishing step right after that — formally **HKDF** — shapes those raw bytes into **two precise outputs side by side**: the **lockbox combination** (`KEK`) that the dial expects, and a separate **reader's seal** (`authKey`) you'll use to prove who you are at the front desk. The slow step (Argon2id) is the expensive one that makes guessing infeasible; the fast step (HKDF) just splits and shapes. Same ingredients, two outputs — one private, one for the librarian.

> **Why is Argon2id deliberately slow?** ~0.5 s of compute and 64 MB of RAM per attempt sounds like a lot to spend on a single login, but that's the whole point — the slowness isn't accidental, it's the defense.
>
> An attacker who steals the librarian's records walks away with **impressions** (`authKeyHash`), not seals. To recover anyone's password, they have to **guess passwords through the same recipe**: type a guess, run Argon2id with that user's salt, get a candidate authKey, hash it, compare to the stored impression. Every guess costs them ~0.5 s + 64 MB of RAM.
>
> - Trying a 100-million-entry leaked password list against a single user: **~1.5 years of nonstop compute** per CPU core. Online brute-force (probing the live API) is even worse — rate-limited and watched.
> - **Memory-hard.** The 64 MB requirement is the part that hurts attackers the most: GPUs and ASICs — where attackers usually find cheap parallel speed — choke on memory-hard workloads. Argon2id was designed precisely to deny them that shortcut.
> - **Tunable.** As hardware gets faster over the years, foldio can raise the memory and iteration counts (`memory-kb`, `iterations`). New parameters are stored on the user's record alongside the salt, and the next login automatically picks them up. Old accounts can be migrated lazily on next password change.
>
> Meanwhile, your honest login costs you exactly one ~0.5 s grind per visit. The asymmetry is the entire point: **cheap for you, ruinous at scale for an attacker**.

<svg viewBox="0 0 800 260" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em auto">
  <title>The recipe in motion — two outputs</title>
  <g font-family="sans-serif">
    <rect x="20" y="40" width="180" height="56" rx="6" fill="#fff" stroke="#cbd5f0" stroke-width="2"/>
    <text x="110" y="62" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">password</text>
    <text x="110" y="78" text-anchor="middle" font-size="9" fill="#777">in your head only</text>
    <text x="110" y="90" text-anchor="middle" font-size="9" fill="#a55">(secret)</text>
    <rect x="20" y="144" width="180" height="56" rx="6" fill="#fff" stroke="#cbd5f0" stroke-width="2"/>
    <text x="110" y="166" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">lockbox serial number</text>
    <text x="110" y="182" text-anchor="middle" font-size="9" fill="#777">visible on the lockbox</text>
    <text x="110" y="194" text-anchor="middle" font-size="9" fill="#888">(public — the salt)</text>
  </g>
  <path d="M 200 68 L 290 110" stroke="#555" stroke-width="1.5" marker-end="url(#rca)"/>
  <path d="M 200 172 L 290 130" stroke="#555" stroke-width="1.5" marker-end="url(#rca)"/>
  <g font-family="sans-serif">
    <rect x="300" y="90" width="180" height="60" rx="8" fill="#f0f4ff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="390" y="110" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f">slow recipe</text>
    <text x="390" y="128" text-anchor="middle" font-size="11" fill="#555">Argon2id + HKDF</text>
    <text x="390" y="142" text-anchor="middle" font-size="9" fill="#777">~0.5 s · 64 MB RAM</text>
    <text x="390" y="170" text-anchor="middle" font-size="10" font-style="italic" fill="#555">→ 32 B raw → HKDF → 2 × 32 B</text>
  </g>
  <path d="M 480 110 L 590 68" stroke="#555" stroke-width="2" marker-end="url(#rca)"/>
  <path d="M 480 130 L 590 172" stroke="#555" stroke-width="2" marker-end="url(#rca)"/>
  <g font-family="sans-serif">
    <rect x="600" y="40" width="180" height="56" rx="6" fill="#fff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="690" y="62" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">lockbox combination</text>
    <text x="690" y="78" text-anchor="middle" font-size="9" fill="#777">32 bytes — first half</text>
    <text x="690" y="90" text-anchor="middle" font-size="9" fill="#888">("KEK") — stays at home</text>
    <rect x="600" y="144" width="180" height="56" rx="6" fill="#fff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="690" y="166" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">reader's seal</text>
    <text x="690" y="182" text-anchor="middle" font-size="9" fill="#777">32 bytes — second half</text>
    <text x="690" y="194" text-anchor="middle" font-size="9" fill="#888">("authKey") — for the librarian</text>
  </g>
  <text x="400" y="232" text-anchor="middle" font-size="11" fill="#555" font-family="sans-serif">Same password + same serial number → same combination AND same seal, every time.</text>
  <text x="400" y="248" text-anchor="middle" font-size="11" fill="#555" font-family="sans-serif">Different serial numbers → different outputs, even if two people share a password.</text>
  <defs>
    <marker id="rca" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto">
      <path d="M0,0 L0,6 L9,3 z" fill="#555"/>
    </marker>
  </defs>
</svg>

#### The lockbox combination (`KEK`)

This is the long string the dial expects. The recipe is **deterministic** — same password + same serial number in, same combination out, every single time. Your phone re-runs the recipe each time you need to open the lockbox, and rebuilds the same combination. **The combination never leaves your phone.**

**Why mix in the serial number?** (Reminder: the serial number is the **`salt`** — the same 16-byte tag stamped on the side of the lockbox.) Without it, two members who picked the same password would end up with the same combination, and a thief who cracked one would have cracked both. With unique serial numbers per lockbox, each member's combination is computed from completely different inputs, so even identical passwords produce wildly different combinations. **Your password gives the recipe its secrecy; the serial number gives it its uniqueness. Both are needed.**

#### The reader's seal (`authKey`)

The recipe's second output doesn't go to the lockbox at all. It's a **reader's seal** — imagine an old-fashioned wax seal, the kind aristocrats used to press into hot wax to mark letters as authentically theirs. Every reader has their own unique seal, with a pattern only their specific password + serial-number combination can produce. Your phone produces your seal fresh from the recipe whenever you need to prove who you are.

**Why does the librarian need a seal at all?** It's the only thing they have to verify it's really you. They never see your password (it's secret), they never see your manuscript key (they couldn't decrypt anything anyway), and your lockbox serial number is public. The seal is uniquely yours, derived freshly from your password + your serial number every time, and it's the librarian's one and only proof that the visitor at the desk knows the password.

**When is the seal actually used?** Only at the **front desk**, and only at three specific moments. Outside the desk — locking and unlocking your pages in your private study room — the seal does nothing. That work belongs to the manuscript key, which lives in your study and never crosses the counter. **The seal authenticates you; the manuscript key encrypts your files. Two different keys, two different jobs, never confused.**

The three moments that need the seal:

1. **Registration (your very first visit).** Hand over: email, **seal**, **lockbox's serial number**, the **locked lockbox itself**, and the **recipe parameters** (Argon2id memory/iterations/parallelism). The librarian needs all of these to set up your record from scratch.
2. **Login (every later visit).** Hand over: email and seal. That's it. The librarian looks up your record by name, takes the seal's impression, compares it to the stored one. Match → they hand you a **day-pass** (`accessToken`) and a **membership card** (`refreshToken`). Your phone wipes the seal.
3. **Password change.** Hand over: **old seal** (to prove you authorized the change), **new seal**, **new serial number**, and the **new lockbox**.

**One important clarification.** In every one of those three moments, what physically crosses the counter is the **raw seal itself** — the full 32-byte `authKey` — not its impression. **Your phone never pre-stamps the seal.** The librarian receives the seal in their hand and stamps it on their imprint pad on the spot. The impression they store (at registration) and the impression they later compare against (at login, password change) is something **the librarian produces**.

**How does the librarian "take a stamp impression"?** The librarian doesn't keep your seal — too sensitive to leave lying around. Instead, they place it on an **imprint pad**: press it down, peel it back, and what's left is a unique 64-character impression of the seal's pattern. The impression goes into your record; the seal is given back. On every later visit, you produce the same seal again, the librarian imprints it again, and they compare. Match? It's you. (In code, the imprint pad is **SHA-256** and the impression is the **`authKeyHash`**.)

<svg viewBox="0 0 800 280" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em auto">
  <title>Taking a stamp impression of the reader's seal</title>
  <g font-family="sans-serif">
    <rect x="65" y="60" width="14" height="22" rx="3" fill="#1f1f1f"/>
    <circle cx="80" cy="140" r="42" fill="#fff5ed" stroke="#a55" stroke-width="2.5"/>
    <circle cx="80" cy="140" r="33" fill="none" stroke="#a55" stroke-width="1"/>
    <g stroke="#a55" stroke-width="1.5" fill="none">
      <path d="M 62 124 Q 80 114 98 124"/>
      <path d="M 62 156 Q 80 166 98 156"/>
      <line x1="60" y1="140" x2="100" y2="140"/>
    </g>
    <circle cx="80" cy="140" r="6" fill="#a55"/>
    <text x="80" y="208" text-anchor="middle" font-size="12" font-weight="700" fill="#1f1f1f">reader's seal</text>
    <text x="80" y="224" text-anchor="middle" font-size="10" fill="#777">(authKey, 32 B)</text>
    <path d="M 175 140 L 275 140" stroke="#555" stroke-width="2" marker-end="url(#impa)"/>
    <text x="225" y="128" text-anchor="middle" font-size="11" font-style="italic" fill="#555">press &amp; peel</text>
    <text x="225" y="158" text-anchor="middle" font-size="9" fill="#888">(librarian imprints it)</text>
    <rect x="285" y="80" width="200" height="120" rx="10" fill="#f0f4ff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="385" y="106" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f">imprint pad</text>
    <text x="385" y="124" text-anchor="middle" font-size="11" fill="#555">SHA-256</text>
    <line x1="305" y1="138" x2="465" y2="138" stroke="#cbd5f0" stroke-width="1"/>
    <g transform="translate(385, 168)" stroke="#888" stroke-width="1" fill="none">
      <circle cx="0" cy="0" r="20"/>
      <circle cx="0" cy="0" r="14"/>
      <line x1="-15" y1="0" x2="15" y2="0"/>
      <circle cx="0" cy="0" r="3" fill="#888"/>
    </g>
    <path d="M 495 140 L 595 140" stroke="#555" stroke-width="2" marker-end="url(#impa)"/>
    <rect x="605" y="80" width="180" height="120" rx="6" fill="#fff" stroke="#999" stroke-width="1.5"/>
    <text x="695" y="106" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">e3b0c44298fc1c14</text>
    <text x="695" y="120" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">9afbf4c8996fb924</text>
    <text x="695" y="134" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">27ae41e4649b934c</text>
    <text x="695" y="148" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">a495991b7852b855</text>
    <text x="695" y="178" text-anchor="middle" font-size="12" font-weight="700" fill="#1f1f1f">stamp impression</text>
    <text x="695" y="194" text-anchor="middle" font-size="10" fill="#777">(authKeyHash, 64 hex chars)</text>
    <path d="M 690 234 Q 400 256 195 234" stroke="#a55" stroke-width="1.5" fill="none" stroke-dasharray="5 4"/>
    <text x="412" y="272" text-anchor="middle" font-size="10" fill="#a55" font-style="italic">one-way — an impression can never be reversed back into the seal</text>
  </g>
  <defs>
    <marker id="impa" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto">
      <path d="M0,0 L0,6 L9,3 z" fill="#555"/>
    </marker>
  </defs>
</svg>

The clever property: the imprint pad is **one-way**. The librarian can take any seal and produce its impression, but **cannot work backward from an impression to reconstruct the seal**. So if the librarian's records are stolen tomorrow, the thief walks away with impressions, not seals — useless for impersonating you, useful only for trying to brute-force passwords (which Argon2id makes impossibly slow).

### Putting Section 1 together

```
your password (in your head, secret)
   +
your lockbox serial number (visible on the lockbox, public)
        ↓ Argon2id slow grind (~0.5 s) → 32 B raw key material
        ↓ HKDF fast polish → 2 × 32 B
   lockbox combination (KEK)  +  reader's seal (authKey)
        ↓ KEK opens
   key lockbox (wrappedMasterKey)
        ↓ reveals
   manuscript key (masterKey)
        ↓ encrypts
   every page of your work (chunked — see Section 10)
```

You only memorize the password. The serial number you can read off the lockbox at any time, or your phone keeps a copy.

---

## 2. Mapping — story to code

| In the story | Real name | Notes |
|---|---|---|
| The library | the system as a whole | Spring Boot server + Android app |
| The librarian | **server** (Spring Boot) | shelves things, verifies identity, never reads contents |
| The front desk | the API endpoint | every interaction with the librarian goes through the desk |
| The special-collections drawer | encrypted storage on the server | holds key lockbox + sealed manuscripts |
| The private study room | the **client** (Android app) | where decryption happens, librarian cannot see |
| Your password | **password** | memorized, never written down, never spoken to the librarian |
| Your lockbox serial number | **salt** (16 bytes) | unique per researcher, public, on your card |
| The slow grinding step of the recipe | **Argon2id** (the KDF) | takes ~0.5 s and 64 MB; produces 32 bytes of raw key material |
| The fast polishing step right after | **HKDF** | takes Argon2id's raw 32 bytes and shapes them into the two outputs needed (KEK + authKey). HKDF also generates per-chunk nonces during file encryption (Section 10). |
| Your reader's seal | **authKey** (32 B, one HKDF output) | shown to the librarian to prove identity |
| Your lockbox combination | **KEK** (32 B, the other HKDF output) | used in the study room to dial open the key lockbox |
| Stamp impression on file at the librarian | **authKeyHash** = `SHA-256(authKey)` | librarian compares incoming seals to this; cannot reverse it |
| The key lockbox | **wrappedMasterKey** (60 bytes) | holds the manuscript key, sealed with the KEK using AES-GCM |
| The manuscript key | **masterKey** (32 B) | unique random key, generated once at registration, never rotated, encrypts every page directly |
| A sealed page | **encrypted chunk** (≤5 MB) | one piece of one manuscript, sealed by `[nonce][ciphertext][GCM tag]` envelope |
| The unique sealing pattern per page | **HKDF-derived nonce** (12 B per chunk) | derived deterministically from `(masterKey, fileId, versionId, chunkIndex)`. Guarantees uniqueness across chunks. |
| The page's position tag | **AAD** (additional authenticated data) | binds each chunk to its position: `fileId ‖ versionId ‖ chunkIndex ‖ chunkCount ‖ isLastChunk`. Prevents reordering or truncation attacks. |
| Your sealed manuscripts | **encrypted user files** | stored on the server (in S3); each manuscript is many sealed pages |
| A day reading-pass | **accessToken** (JWT, 2 h) | shown for every action during a visit |
| A weekly membership card | **refreshToken** (JWT, 7 d) | exchanged for fresh day-passes |

---

## 3. The wrap layer in one sentence

> The manuscript key (which locks everything) lives **inside the key lockbox**. The key lockbox is opened by your lockbox combination (which comes from your password). When you change your password, the manuscript key inside the lockbox **does not change** — only the lockbox is re-sealed. So every existing manuscript still opens with the same key.

Without this wrap layer, changing your password would mean re-sealing every manuscript — hours of work for thousands of pages. With it, only the 60-byte lockbox is rewritten. Milliseconds.

---

## 4. Vocabulary

| Term | Plain meaning | Library equivalent |
|---|---|---|
| **byte** | 8 bits | — |
| **random** | generated by the OS, no pattern | a freshly drawn library-card number nobody has ever had |
| **encrypt / decrypt** | scramble / unscramble using a key | lock / unlock with a combination |
| **hash (SHA-256)** | one-way scrambler — input → fixed-size output, can never be reversed | the librarian's imprint pad: takes any input, produces a unique 64-character impression. Same input → same impression. Different input → totally different impression. Cannot be reversed. |
| **salt** | random per-user value attached to the password | your lockbox serial number |
| **password** | what the user types | a secret phrase only you know |
| **KDF (Argon2id)** | slow function that turns a password into a strong key | the slow grinding step at the front desk — deliberate, takes effort, cannot be sped up |
| **HKDF** | fast key-shaping step | shapes Argon2id's output into the two halves needed (KEK + authKey), AND derives a unique nonce per chunk during file encryption |
| **AES-GCM** | symmetric encryption + tamper detection | a tamper-evident lockbox: if anyone tries to pry it, the seal visibly cracks and the lockbox refuses to open |
| **nonce** | a one-time-use number that goes into AES-GCM alongside the key | the unique sealing pattern stamped on a page — must never repeat for the same key, or security collapses |
| **AAD** (additional authenticated data) | extra bytes the GCM tag covers but doesn't encrypt | a small position-tag glued to each sealed page: "I am page 5 of 17 in manuscript ABC" |
| **JWT** | a signed token the server can verify without a DB lookup | a day-pass with the librarian's official seal |
| **client / server** | Android app / Spring Boot app | private study room / the library staff and shelves |

---

## 5. Trust boundary

Three storage locations, each with very different durability and trust:

- **Phone RAM** (your private study room while the app is open) — wiped on app exit, screen-off timeout, or logout. Holds the most sensitive values, but only briefly.
- **Phone disk, Keystore-protected** (your home cabinet, kept in a locked drawer) — survives reboots. Wrapped under a hardware-backed Keystore key (StrongBox / TEE where available), so theft of the device alone doesn't expose it.
- **Server** (the librarian's drawer) — durable, replicated, but **never holds anything readable without the password**. Only public values, one-way fingerprints, and opaque ciphertext.

<svg viewBox="0 0 900 580" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em 0">
  <title>Trust boundary — what lives where AND how it's stored</title>
  <rect x="20" y="20" width="860" height="540" rx="14" fill="#fafafa" stroke="#999" stroke-width="2"/>
  <text x="450" y="44" text-anchor="middle" font-size="13" font-weight="700" fill="#555" font-family="sans-serif">WHERE EACH VALUE LIVES — AND THE STORAGE MECHANISM RECOMMENDED</text>
  <g font-family="sans-serif" font-size="9">
    <rect x="40" y="58" width="14" height="10" rx="2" fill="#fee2e2" stroke="#dc2626"/>
    <text x="60" y="67" fill="#666">ephemeral / abstraction-managed (re-acquired through Keystore)</text>
    <rect x="320" y="58" width="14" height="10" rx="2" fill="#dcfce7" stroke="#16a34a"/>
    <text x="340" y="67" fill="#666">Keystore-wrapped at rest (Android Keystore key + DataStore / SQLCipher)</text>
    <rect x="640" y="58" width="14" height="10" rx="2" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="660" y="67" fill="#666">plain DataStore (low sensitivity, public)</text>
  </g>
  <rect x="40" y="80" width="270" height="470" rx="10" fill="#f0f4ff" stroke="#1f1f1f" stroke-width="2"/>
  <text x="175" y="104" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">PHONE — RAM</text>
  <text x="175" y="122" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">private study room (briefly)</text>
  <text x="175" y="138" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">wiped on app exit / logout / process death</text>
  <g font-family="sans-serif" font-size="10" fill="#1f1f1f">
    <rect x="55" y="160" width="240" height="36" rx="4" fill="#fee2e2" stroke="#dc2626"/>
    <text x="65" y="176">password</text>
    <text x="65" y="190" font-size="8" fill="#666">store: ephemeral local · TTL: seconds</text>
    <rect x="55" y="202" width="240" height="36" rx="4" fill="#fee2e2" stroke="#dc2626"/>
    <text x="65" y="218">KEK (lockbox combination)</text>
    <text x="65" y="232" font-size="8" fill="#666">store: ephemeral local · TTL: seconds</text>
    <rect x="55" y="244" width="240" height="36" rx="4" fill="#fee2e2" stroke="#dc2626"/>
    <text x="65" y="260">authKey (reader's seal)</text>
    <text x="65" y="274" font-size="8" fill="#666">store: ephemeral local · TTL: seconds</text>
    <rect x="55" y="286" width="240" height="44" rx="4" fill="#fee2e2" stroke="#dc2626" stroke-width="2"/>
    <text x="65" y="302" font-weight="700">masterKey (manuscript key)</text>
    <text x="65" y="316" font-size="8" fill="#666">store: CryptoSession abstraction</text>
    <text x="65" y="326" font-size="8" fill="#666">  + Keystore key reference (re-acquire)</text>
    <rect x="55" y="336" width="240" height="36" rx="4" fill="#fee2e2" stroke="#dc2626"/>
    <text x="65" y="352">per-chunk nonce (HKDF-derived)</text>
    <text x="65" y="366" font-size="8" fill="#666">store: ephemeral local · TTL: per chunk</text>
    <rect x="55" y="378" width="240" height="36" rx="4" fill="#fee2e2" stroke="#dc2626"/>
    <text x="65" y="394">plaintext page (read/write buffer)</text>
    <text x="65" y="408" font-size="8" fill="#666">store: streaming buffer · TTL: briefly</text>
  </g>
  <text x="175" y="448" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Most sensitive values live here only,</text>
  <text x="175" y="461" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">and only while strictly needed.</text>
  <text x="175" y="488" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">If lost (process death, GC, screen-off), the</text>
  <text x="175" y="501" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">abstraction re-acquires from Keystore</text>
  <text x="175" y="514" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">or re-prompts the user — never silently fails.</text>
  <rect x="320" y="80" width="270" height="470" rx="10" fill="#eef7ee" stroke="#1f1f1f" stroke-width="2"/>
  <text x="455" y="104" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">PHONE — DISK</text>
  <text x="455" y="120" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">survives reboots</text>
  <text x="455" y="134" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">device theft alone doesn't expose it</text>
  <g font-family="sans-serif" font-size="10" fill="#1f1f1f">
    <rect x="335" y="150" width="240" height="36" rx="4" fill="#dcfce7" stroke="#16a34a"/>
    <text x="345" y="166">salt (lockbox serial number)</text>
    <text x="345" y="180" font-size="8" fill="#666">store: DataStore + Keystore-managed AES-GCM key · account life</text>
    <rect x="335" y="192" width="240" height="36" rx="4" fill="#dcfce7" stroke="#16a34a"/>
    <text x="345" y="208">wrappedMasterKey (lockbox)</text>
    <text x="345" y="222" font-size="8" fill="#666">store: DataStore + Keystore-managed AES-GCM key · account life</text>
    <rect x="335" y="234" width="240" height="36" rx="4" fill="#dcfce7" stroke="#16a34a"/>
    <text x="345" y="250">accessToken (day-pass)</text>
    <text x="345" y="264" font-size="8" fill="#666">store: DataStore + Keystore-managed AES-GCM key · 2 h</text>
    <rect x="335" y="276" width="240" height="36" rx="4" fill="#dcfce7" stroke="#16a34a"/>
    <text x="345" y="292">refreshToken (membership card)</text>
    <text x="345" y="306" font-size="8" fill="#666">store: DataStore + Keystore-managed AES-GCM key · 7 d sliding</text>
    <rect x="335" y="318" width="240" height="36" rx="4" fill="#dcfce7" stroke="#16a34a"/>
    <text x="345" y="334">SQLCipher local DB (file cache)</text>
    <text x="345" y="348" font-size="8" fill="#666">store: SQLCipher · passphrase in Keystore</text>
    <rect x="335" y="360" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="345" y="376">kdf params (Argon2id memory/iter/par)</text>
    <text x="345" y="390" font-size="8" fill="#666">store: plain DataStore · public values</text>
  </g>
  <text x="455" y="430" text-anchor="middle" font-size="10" font-weight="700" fill="#16a34a" font-family="sans-serif">Sensitive values: Keystore-wrapped.</text>
  <text x="455" y="444" text-anchor="middle" font-size="10" font-weight="700" fill="#ca8a04" font-family="sans-serif">Public values: plain DataStore is fine.</text>
  <text x="455" y="468" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Each value's AES-GCM key lives in the</text>
  <text x="455" y="481" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Android Keystore (StrongBox / TEE-backed</text>
  <text x="455" y="494" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">where the device supports it); ciphertext in DataStore.</text>
  <text x="455" y="516" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Storage choice = sensitivity tier.</text>
  <text x="455" y="529" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Don't put public values in encrypted</text>
  <text x="455" y="542" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">stores; don't put secrets in plain ones.</text>
  <rect x="600" y="80" width="270" height="470" rx="10" fill="#fff5ed" stroke="#1f1f1f" stroke-width="2"/>
  <text x="735" y="104" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f" font-family="sans-serif">SERVER (Spring Boot)</text>
  <text x="735" y="120" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">Postgres + S3</text>
  <text x="735" y="134" text-anchor="middle" font-size="9" fill="#777" font-family="sans-serif">never holds plaintext content</text>
  <g font-family="sans-serif" font-size="10" fill="#1f1f1f">
    <rect x="615" y="150" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="166">email</text>
    <text x="625" y="180" font-size="8" fill="#666">store: Postgres column · public</text>
    <rect x="615" y="192" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="208">salt</text>
    <text x="625" y="222" font-size="8" fill="#666">store: Postgres column · public</text>
    <rect x="615" y="234" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="250">authKeyHash (impression)</text>
    <text x="625" y="264" font-size="8" fill="#666">store: Postgres column · one-way hash</text>
    <rect x="615" y="276" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="292">wrappedMasterKey (lockbox)</text>
    <text x="625" y="306" font-size="8" fill="#666">store: Postgres column · already AEAD ciphertext</text>
    <rect x="615" y="318" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="334">kdf params</text>
    <text x="625" y="348" font-size="8" fill="#666">store: Postgres column · public</text>
    <rect x="615" y="360" width="240" height="36" rx="4" fill="#fef3c7" stroke="#ca8a04"/>
    <text x="625" y="376">chunk envelopes</text>
    <text x="625" y="390" font-size="8" fill="#666">store: S3 object · already AEAD ciphertext</text>
    <rect x="615" y="402" width="240" height="36" rx="4" fill="#ffe4e6" stroke="#dc2626"/>
    <text x="625" y="418" fill="#dc2626" font-weight="700">filenames + folder paths</text>
    <text x="625" y="432" font-size="8" fill="#dc2626">store: Postgres column · plaintext (!)</text>
  </g>
  <text x="735" y="468" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">Public values, one-way hashes,</text>
  <text x="735" y="481" text-anchor="middle" font-size="9" fill="#666" font-family="sans-serif">opaque ciphertext — and metadata.</text>
  <text x="735" y="510" text-anchor="middle" font-size="10" font-weight="700" fill="#dc2626" font-family="sans-serif">filenames + folder paths are</text>
  <text x="735" y="524" text-anchor="middle" font-size="10" font-weight="700" fill="#dc2626" font-family="sans-serif">NOT zero-knowledge today.</text>
</svg>

The picture above tells the whole trust story at a glance. **The server never sees** your password, the KEK, the authKey (it sees the seal once at auth and stamps it immediately into a one-way impression), the masterKey, or the plaintext content of any file. It only ever sees public values (email, salt, kdf params), one-way hashes (authKeyHash), and opaque ciphertext (wrappedMasterKey, chunk envelopes).

#### A note on Android storage tiers and abstractions

Each sensitive value lives behind an **abstraction layer** whose backing store is chosen by sensitivity:

- **Most sensitive in-RAM values (`masterKey`, `KEK`).** Held by an abstraction (`CryptoSession`) that pairs an in-memory copy with a **Keystore-protected fallback**. If the in-memory copy is wiped (screen-off timeout, process death, GC, configuration change), the abstraction transparently re-acquires the value through the Android Keystore — which **never returns raw key bytes**. Instead, the Keystore returns an **opaque key reference** that performs encrypt/decrypt operations without the bytes ever entering the JVM heap. The raw key material lives only inside the secure hardware boundary; the JVM only ever holds a handle to it.
- **Persistent-but-sensitive (`wrappedMasterKey`, `salt`, `accessToken`, `refreshToken`).** Stored in **DataStore as ciphertext**, encrypted with AES-GCM under a **Keystore-managed key** (hardware-backed via StrongBox / TEE where the device supports it). The Keystore key never leaves the secure-hardware boundary. (`androidx.security.crypto.EncryptedSharedPreferences`, the older convenience API for this exact pattern, was deprecated in 2024 — the Keystore-managed-key + DataStore pattern is the modern direct equivalent.)
- **Lower sensitivity (`kdf` params).** Plain DataStore is fine — these values are public by design.

The rest of the app simply calls `cryptoSession.masterKey` (or whatever the abstraction exposes) and doesn't need to know whether that value came from RAM, was re-acquired through a Keystore reference, or required re-prompting the user. The trust boundary stays the same; what changes is **how robustly each tier survives Android's lifecycle hazards** — process death, configuration changes, GC — without compromising security.

**One caveat called out in red on the diagram:** filenames and folder paths are stored in plaintext columns on the server today, so search and listing can run server-side. Content is fully zero-knowledge; **metadata is not**. See Section 13 for the trade-off discussion.

---

## 6. Day One — joining the library (registration)

Picture your very first visit. You open the app, type an email, type a new password, hit "Sign up." Behind the curtain, your phone runs through this in a few seconds:

1. **Forge the manuscript key.** Phone draws 32 random bytes from `SecureRandom`. This is the `masterKey`. It is generated **exactly once**, here, and never regenerated again for the lifetime of the account.
2. **Stamp a serial number on a fresh lockbox.** Phone draws 16 random bytes — your `salt`.
3. **Run the slow recipe.** `Argon2id(password, salt, m=64MB, t=3, p=1) → 32 bytes raw`. Then `HKDF(raw)` shapes those bytes into two halves: the **lockbox combination** (`KEK`, 32 B) and the **reader's seal** (`authKey`, 32 B).
4. **Build the lockbox.** Drop the manuscript key inside, set the dial to the KEK, engage the tamper-evident seal: `wrappedMasterKey = AES-GCM(plaintext = masterKey, key = KEK, iv = random12) → 12 B IV + 32 B ciphertext + 16 B GCM tag = 60 B`.
5. **Walk to the front desk.** Hand the librarian: email, **authKey**, **salt**, **wrappedMasterKey**, **kdfFunction/kdfMemoryKb/kdfIterations/kdfParallelism**.

`POST /auth/register` with that bundle. Server-side:

6. **Take the seal's impression.** `authKeyHash = SHA-256(authKey)`. The raw authKey is wiped; only the impression is stored.
7. **Save the row.** `users(email, authKeyHash, salt, kdf*, wrappedMasterKey, ...)`.
8. **Send a welcome letter.** Email verification token issued.
9. **Issue tokens.** A `refreshToken` (membership card, 7 d) and `accessToken` (day-pass, 2 h).

Your phone wipes the password and the KEK from RAM. The masterKey stays in `CryptoSession` for the rest of the active session.

> **What did the librarian see?** Email (yes), salt (yes — it's public), authKey (yes — once, hashed immediately), recipe parameters (yes — public), wrappedMasterKey (yes — opaque ciphertext, can't open). The librarian never saw the password, never saw the KEK, never saw the masterKey.

---

## 7. Day Two — visiting the library to read (login)

You open the app again. The masterKey is no longer in memory — it's gone since last session. You type your password again to recover everything.

1. **[Phone]** Send the librarian your email: `POST /auth/params { email }`.
2. **[Counter → Phone]** Librarian returns your salt + recipe parameters. (For *unknown* emails the librarian computes a deterministic synthetic salt = `HMAC-SHA-256(serverSecret, email)` and returns it — same shape and entropy as a real salt, so an attacker can't tell whether an email is registered. See "anti-enumeration" note below.)
3. **[Phone]** Run the slow recipe: Argon2id(password, salt) → raw → HKDF → KEK + authKey. (~0.5 s of grinding.)
4. **[Phone → Counter]** `POST /auth/login { email, authKey }`. Hand over the freshly-rebuilt seal.
5. **[Server]** Take its impression: `SHA-256(authKey)`. Compare to the stored `authKeyHash`. Match? It's you.
6. **[Counter → Phone]** Librarian returns: `wrappedMasterKey`, `accessToken` (day-pass, 2 h), `refreshToken` (membership card, 7 d).
7. **[Phone, in your study room]** Dial the lockbox open with the KEK: `masterKey = AES-GCM-decrypt(wrappedMasterKey, KEK)`. The tamper seal verifies first — if anyone messed with the lockbox, this throws `AEADBadTagException` and the phone refuses to open it. (Bonus: this doubles as your "wrong password" check — if the password was wrong, the KEK is wrong, the tamper check fails, and you didn't even need to ask the server.)
8. **[Phone]** Wipe password, KEK. Keep masterKey in `CryptoSession` (RAM only). Persist accessToken + refreshToken (Keystore-protected).
9. **[Phone]** From here on, every protected request uses the day-pass: `Authorization: Bearer <accessToken>`. The librarian validates the JWT signature in microseconds, no DB lookup. The slow recipe ran once for the whole visit.

### Why the librarian gives a salt to *anyone* who asks

The first step of login (`POST /auth/params { email }`) looks dangerous at first glance: the librarian hands out salt + recipe parameters for any email anyone names. Couldn't a stranger walk up, name `alice@example.com`, and tell whether alice is a member by whether the librarian replies "here are her params" vs. "no such member"? That kind of leak — **email enumeration** — would let attackers harvest a list of every registered user just by probing addresses.

Foldio guards against this by making the librarian respond with the **same shape of answer** no matter who's being asked about:

- **For a real member:** look up the row, return that member's actual `salt` and KDF parameters.
- **For an unknown email:** compute a **deterministic synthetic salt** from the email + a server-side secret (`HMAC-SHA-256(serverSecret, email)`), and return *that*, paired with the standard KDF parameters. The synthetic salt is indistinguishable from a real one — same length, same shape, same entropy profile.

Two properties make this work:

1. **Determinism.** Probing the same unknown email twice yields the same fake salt — just like a real account yields its same real salt. An attacker can't even use "did the answer change?" as a signal.
2. **Server-side secret.** The attacker doesn't know the server secret, so they can't reproduce the synthetic salt themselves to compare.

The only path the attacker has left is to actually try logging in: spend ~0.5 s of Argon2id locally, send the resulting authKey to `POST /auth/login`, and observe a generic `401 auth failed`. That's the same response they'd get if they'd guessed alice's real password incorrectly. **Registered vs. unregistered is invisible.**

(In code this is `AuthParamsService.fetch(email)` — same endpoint, same response shape, no enumeration leak. Spec reference: FR-011 / SC-011.)

---

## 8. Token lifecycle — the day-pass and the membership card

The day-pass (`accessToken`) is a JWT signed by the server (HS384, 2-hour TTL). It's how every protected request identifies you without re-doing the slow recipe. Stateless: the librarian verifies the JWT signature in microseconds and grants the request.

The membership card (`refreshToken`) is a JWT with a longer TTL (7 days). When the day-pass expires, the phone hands the membership card to `POST /auth/refresh` and gets a fresh day-pass. Sliding inactivity window: if you don't visit for 30 days, the membership card stops working and you have to log in again from scratch.

On password change or logout, **all** day-passes and membership cards tied to the user are torn up at once — every device is booted out at the same time as a safety measure.

---

## 9. Password change — re-sealing the lockbox

> **The one-line idea.** When you change your password, the **manuscript key inside the lockbox does not change**. Only the **lockbox itself is rebuilt** — new serial number stamped on the side, new combination on the dial, new tamper-evident seal across the lid — with the same manuscript key dropped back inside. Your sealed manuscripts on the librarian's shelves are untouched, because the key that locks them is the same as before. Password change is a 60-byte rewrite, not a re-encryption of every page.

You decide to change your password. Behind the curtain:

1. Type **old password** (to authorize) and **new password**.
2. Phone runs the slow recipe with **old password + old salt**, gets the old KEK back, dials open the existing lockbox, takes the manuscript key out.
3. Phone draws a **fresh salt** for the new lockbox. (This is mandatory: the password-change API requires a new salt as part of the new credential bundle. The salt rotates *only* and *always* with a password change.)
4. Phone runs the slow recipe again with **new password + new salt** → new KEK + new authKey.
5. Phone **rebuilds the lockbox**: stamps the new serial number, sets the dial to the new KEK, drops the **same manuscript key** back inside, locks it.
6. Phone hands the librarian: **old reader's seal** (to prove you authorized this), **new reader's seal**, **new salt**, **new lockbox**.
7. Librarian swaps your record for the new values, then **tears up every membership card and day-pass** tied to the old credentials. Every device gets booted out simultaneously. Next visit from any device requires the new password.

**Notice what did not happen.** Not one of your sealed manuscripts was touched. Not one was downloaded, decrypted, re-locked, or re-uploaded. Every page on the librarian's shelves still opens with the **same manuscript key** as before — only the wrapper around it (the lockbox) was rebuilt. With the wrap layer in between, password change is a 60-byte rewrite. Milliseconds.

> **A side note — what happens when a stranger asks for someone else's salt?** The librarian gives the same shape of answer for a real member (real salt) as for an unknown email (deterministic synthetic salt = `HMAC-SHA-256(serverSecret, email)`). The stranger can't tell registered from unregistered — see Section 7 step 2.

> **A note on suspected `masterKey` compromise.** Because the manuscript key never changes, an attacker who got hold of an old copy of your lockbox AND your old password (before you changed it) could decrypt every file you've ever uploaded — past, present, and future. Foldio does not currently offer a "rotate my manuscript key" action; the operationally feasible response is to change your password (which kicks all sessions out and protects against attackers who have *only* the old password) and treat any pre-compromise files as potentially exposed. Why no rotate-key feature? See **Section 11**.

---

## 10. Chunked encryption — how each manuscript is sealed page by page

Up to this point we've talked about the manuscript key sealing pages, in the singular. In reality, manuscripts can be huge — gigabytes — and you can't seal a gigabyte as one block. AES-GCM has a hard ceiling of ~64 GB per single encryption call, and even before that ceiling, you'd be unable to start uploading until the whole file was encrypted (and undable to resume a failed upload in the middle).

So the system splits each manuscript into **pages** of at most 5 MB. Each page is sealed individually with the manuscript key, and the librarian shelves them as a numbered set. To reassemble the manuscript on the phone, the reader downloads the pages and unseals each one.

### Anatomy of a sealed page

Every page that leaves your study room for the librarian's shelves has the same physical shape — a small **bundle** with three parts inside, plus a **position label glued to the outside**.

<svg viewBox="0 0 800 380" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em auto">
  <title>Anatomy of a sealed page</title>
  <g font-family="sans-serif">
    <text x="250" y="22" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f">A sealed page bundle</text>
    <rect x="100" y="40" width="300" height="290" rx="8" fill="#fff" stroke="#1f1f1f" stroke-width="2"/>
    <rect x="120" y="60" width="260" height="54" rx="4" fill="#fff5ed" stroke="#a55"/>
    <text x="250" y="80" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">SEALING-PATTERN STAMP</text>
    <text x="250" y="94" text-anchor="middle" font-size="9" fill="#666">12 B — the nonce, unique to this page</text>
    <text x="250" y="108" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#a55">a4 7e c2 9f 8b 1d 3f 04 8c 71 ee b6</text>
    <rect x="120" y="124" width="260" height="124" rx="4" fill="#f0f4ff" stroke="#cbd5f0"/>
    <text x="250" y="144" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">SCRAMBLED WRITING</text>
    <text x="250" y="158" text-anchor="middle" font-size="9" fill="#666">same length as the original page</text>
    <text x="250" y="180" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">5a 92 0d ca f8 41 e1 b7 39 6c 50 8d</text>
    <text x="250" y="194" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">7e 22 4f c1 b9 0e 38 a5 91 1c db 7f</text>
    <text x="250" y="208" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#aaa">e8 4b 02 95 ad 6c 71 12 fe 4d 80 c3</text>
    <text x="250" y="234" text-anchor="middle" font-size="9" fill="#888" font-style="italic">meaningless ink without the manuscript key</text>
    <rect x="120" y="258" width="260" height="54" rx="4" fill="#eef7ee" stroke="#bcd9bc"/>
    <text x="250" y="278" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">TAMPER-CHECK RIBBON</text>
    <text x="250" y="292" text-anchor="middle" font-size="9" fill="#666">16 B — the GCM tag, breaks if anyone fiddles</text>
    <text x="250" y="306" text-anchor="middle" font-size="9" font-family="ui-monospace, monospace" fill="#666">2c 41 db 8f 17 5e 90 a3 64 12 7b ff 8a 0c d5 26</text>
    <path d="M 400 185 L 460 185" stroke="#888" stroke-width="1" stroke-dasharray="3 3"/>
    <text x="430" y="178" text-anchor="middle" font-size="9" fill="#888">glued to the outside</text>
    <rect x="465" y="115" width="280" height="140" rx="6" fill="#fff" stroke="#1f1f1f" stroke-width="1.5" stroke-dasharray="4 2"/>
    <text x="605" y="135" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">POSITION LABEL (AAD)</text>
    <text x="605" y="150" text-anchor="middle" font-size="9" fill="#666">public, plain text, NOT encrypted</text>
    <text x="605" y="164" text-anchor="middle" font-size="9" fill="#666">— but covered by the ribbon</text>
    <text x="479" y="190" font-size="10" font-family="ui-monospace, monospace" fill="#1f1f1f">fileId      = ABC-...</text>
    <text x="479" y="206" font-size="10" font-family="ui-monospace, monospace" fill="#1f1f1f">versionId   = 3</text>
    <text x="479" y="222" font-size="10" font-family="ui-monospace, monospace" fill="#1f1f1f">chunkIndex  = 5</text>
    <text x="479" y="238" font-size="10" font-family="ui-monospace, monospace" fill="#1f1f1f">chunkCount  = 17</text>
    <text x="479" y="254" font-size="10" font-family="ui-monospace, monospace" fill="#1f1f1f">isLastChunk = false</text>
    <text x="400" y="358" text-anchor="middle" font-size="10" fill="#a55" font-style="italic">↑ the tamper-check ribbon's braid is computed from STAMP + SCRAMBLED WRITING + LABEL ↑</text>
  </g>
</svg>

Walk around the bundle and look at each part:

**1. The sealing-pattern stamp on top (12 bytes — the `nonce`).** A small wax stamp pressed onto the front. Anyone can see it; it's not a secret. Its only job is to be **unique to this one page** — different from every other page ever sealed with this manuscript key. The next sub-section explains how that uniqueness is guaranteed.

**2. The scrambled writing in the middle (the `ciphertext`).** Your original page, scrambled through AES-GCM with the manuscript key plus this page's specific sealing pattern. To anyone without the manuscript key, it's meaningless ink. It is **exactly the same length** as the original page — no padding overhead, no extra length signal beyond what was already obvious from the bundle's size.

**3. The tamper-check ribbon at the bottom (16 bytes — the `GCM tag`).** A small braided ribbon, computed at sealing time from the manuscript key + the sealing pattern + the scrambled writing + the position label (see #4). It is the **per-page equivalent of the lockbox's tamper-evident seal in Section 1**: if anyone changes a single byte of any input, the braid pattern stops matching what the manuscript key expects, and the page refuses to open at unsealing. AES-GCM throws `AEADBadTagException` instead of returning even one byte of plaintext. **No "best effort" decryption** — either the bundle is byte-perfect or you don't get to see anything.

Glued to the outside of the bundle (not part of the wax-sealed contents) is:

**4. The position label (the `AAD`, additional authenticated data).** A handwritten label that says, in plain text, *"I am page 5 of 17 in manuscript ABC version 3, and I am not the last page."* Anyone can read it; it's not encrypted. But — crucially — the tamper-check ribbon **also covers the label**. If anyone re-labels the bundle (changing the page number, the manuscript ID, the version, the total count), the ribbon breaks and the page refuses to open. We come back to exactly what each label field stops in the AAD sub-section below.

A 5 MB readable page becomes a (5 MB + 28 byte) sealed bundle with a small position label glued to the outside. Every page foldio stores looks like this.

### The pattern-weaving machine — where each page's sealing pattern comes from

Look back at the bundle. The sealing-pattern stamp on top is small (12 bytes) and visible. It is not a secret. But it has one job that, if blown, is **catastrophic** to the security of the whole vault.

AES-GCM has one rule that, if broken, destroys all security: **never use the same (manuscript key, sealing pattern) pair twice**. If two pages were sealed with the same manuscript key and the same pattern, an attacker who gets both ciphertexts can XOR them together and recover information about both plaintexts at once. This is not "weakened" — it's a complete break. So every sealing pattern, across the user's entire vault, across years, across devices, must be **unique**.

There are three honest ways to ensure that:

- **Roll dice for each page** (random 12-byte pattern). Works in the short run, but with one manuscript key sealing pages for years, the birthday paradox eventually catches up — around 2³² patterns in, two pages will accidentally roll the same number.
- **Use a counter.** "This is the 47,118th page I've ever sealed." Trivially unique, but requires every device to remember which counters it has already used — across reboots, across devices, across years. Operationally a nightmare to keep correct.
- **Weave the pattern from coordinates that are already guaranteed unique.** This is what foldio does.

The pattern-weaving machine is the **same HKDF you met in Section 1** — the fast polishing step that turned Argon2id's raw output into KEK + authKey. Same machine, reused for a different job: weaving a 12-byte sealing pattern for each page from coordinates the system already knows are unique.

```
weaving machine inputs:
  • the manuscript key  (the "thread material" — secret, never leaves the phone)
  • "I am page N of file F version V"  (the "pattern label" — public, guaranteed unique)
weaving machine output:
  • a 12-byte sealing pattern, deterministic, unforgeable without the thread
```

In code:

```
nonce = HKDF-SHA-256(masterKey, info = fileId ‖ versionId ‖ chunkIndex)[0..12]
```

What this gives you:

- **Uniqueness by construction.** Every page in the vault has a different `(fileId, versionId, chunkIndex)` triple. Different inputs → totally different woven pattern. **No collision is possible by design**, ever — not "with high probability," not "until 2³² pages," but never.
- **Determinism.** The same coordinates always yield the same pattern. This is the trick that makes partial-upload retries clean: if chunk 47 fails mid-upload, the phone re-runs the weaver with the same coordinates, gets the same pattern, re-encrypts to the same bytes, and uploads. The re-tried bundle is bit-for-bit identical to what would have arrived if the first try had succeeded.
- **No cross-device coordination needed.** Two phones that both happen to seal manuscript ABC version 3 page 5 will compute the exact same sealing pattern — but they'd never *both* be sealing the same page in the first place, since `versionId` changes whenever the manuscript is modified.
- **Massive headroom.** HKDF with a 256-bit manuscript key has roughly 2⁴⁸ unique outputs of headroom — around **1.4 billion terabytes** of pages — before a collision becomes mathematically likely. Foldio's per-user quota is many orders of magnitude below that.

The same HKDF machine, two roles:

| Role | Inputs | Output | Frequency |
|---|---|---|---|
| Login (Section 1) | Argon2id raw 32 B + salt | 32 B KEK + 32 B authKey | once per login (~0.5 s upstream) |
| Per-page sealing (Section 10) | manuscript key + (fileId ‖ versionId ‖ chunkIndex) | 12 B sealing pattern | once per page (microseconds) |

It's the same algorithmic primitive doing both jobs.

<svg viewBox="0 0 760 280" xmlns="http://www.w3.org/2000/svg" style="max-width:100%;height:auto;display:block;margin:1em auto">
  <title>Per-chunk nonce derivation via HKDF</title>
  <g font-family="sans-serif">
    <rect x="20" y="40" width="200" height="60" rx="6" fill="#fff" stroke="#cbd5f0" stroke-width="2"/>
    <text x="120" y="62" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">manuscript key</text>
    <text x="120" y="78" text-anchor="middle" font-size="9" fill="#777">(masterKey, 32 B)</text>
    <text x="120" y="92" text-anchor="middle" font-size="9" fill="#a55">RAM only, never sent</text>
    <rect x="20" y="130" width="200" height="106" rx="6" fill="#fff" stroke="#bbb" stroke-width="1.5"/>
    <text x="120" y="150" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">page coordinates</text>
    <text x="120" y="172" text-anchor="middle" font-size="10" font-family="ui-monospace, monospace" fill="#555">fileId</text>
    <text x="120" y="190" text-anchor="middle" font-size="10" font-family="ui-monospace, monospace" fill="#555">versionId</text>
    <text x="120" y="208" text-anchor="middle" font-size="10" font-family="ui-monospace, monospace" fill="#555">chunkIndex</text>
    <text x="120" y="226" text-anchor="middle" font-size="9" fill="#888">(public — known to server)</text>
    <path d="M 220 70 L 310 130" stroke="#555" stroke-width="1.5" marker-end="url(#nca)"/>
    <path d="M 220 180 L 310 150" stroke="#555" stroke-width="1.5" marker-end="url(#nca)"/>
    <rect x="320" y="120" width="160" height="60" rx="8" fill="#f0f4ff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="400" y="142" text-anchor="middle" font-size="13" font-weight="700" fill="#1f1f1f">HKDF-SHA-256</text>
    <text x="400" y="160" text-anchor="middle" font-size="9" fill="#777">deterministic</text>
    <text x="400" y="174" text-anchor="middle" font-size="9" fill="#777">cheap (microseconds)</text>
    <path d="M 480 150 L 570 150" stroke="#555" stroke-width="2" marker-end="url(#nca)"/>
    <rect x="580" y="120" width="160" height="60" rx="6" fill="#fff" stroke="#1f1f1f" stroke-width="2"/>
    <text x="660" y="142" text-anchor="middle" font-size="11" font-weight="700" fill="#1f1f1f">page nonce</text>
    <text x="660" y="158" text-anchor="middle" font-size="9" fill="#777">12 B — unique per page</text>
    <text x="660" y="172" text-anchor="middle" font-size="9" fill="#888">→ feeds into AES-GCM</text>
    <text x="380" y="262" text-anchor="middle" font-size="11" fill="#555">Same key + same coordinates → same nonce, every time.</text>
    <text x="380" y="276" text-anchor="middle" font-size="11" fill="#555">Different coordinates → totally different nonce — uniqueness by construction.</text>
  </g>
  <defs>
    <marker id="nca" markerWidth="10" markerHeight="10" refX="8" refY="3" orient="auto">
      <path d="M0,0 L0,6 L9,3 z" fill="#555"/>
    </marker>
  </defs>
</svg>

### The tamper-check ribbon — what the GCM tag actually covers

The 16-byte ribbon at the bottom of the bundle is computed at sealing time from **everything the page consists of**:

```
ribbon = AES-GCM-MAC(manuscript key, sealing pattern, scrambled writing, position label)
                          ↑                ↑                  ↑                  ↑
                       secret           public             public             public
                       (key)           (nonce)         (ciphertext)          (AAD)
```

Three of those four inputs are public (anyone can see the stamp, the scrambled writing, the position label). Only the manuscript key is secret. So **the ribbon is unforgeable without the manuscript key, but trivially verifiable with it**. AES-GCM packages encryption and this MAC together — they're not two operations, they're one.

When the reader unseals the page, the manuscript key recomputes what the ribbon *should* look like given the sealing pattern, scrambled writing, and position label that arrived. If the recomputed ribbon matches the one attached to the bundle → the page is byte-perfect, and the writing decrypts. If it doesn't match → something has been altered, and AES-GCM throws `AEADBadTagException` instead of returning a single byte of plaintext. **No partial result, no "best effort" decryption** — either the bundle is intact or you don't get to see anything.

This catches:

- **Anyone editing the scrambled writing** (flipping a single bit in the middle of the ciphertext) — ribbon breaks.
- **Anyone editing the sealing-pattern stamp** (forging a different nonce on the bundle) — ribbon breaks.
- **Anyone editing the position label** (changing "page 5 of 17" to "page 5 of 16") — ribbon breaks.
- **Anyone substituting the entire bundle from elsewhere** (swapping in another page sealed with the same manuscript key) — the position label won't match what the reader expects for slot 5, so verification fails on the position-label check and the ribbon together.

The ribbon is the **per-page equivalent of the lockbox's tamper-evident seal in Section 1**. Same idea, applied to every single sealed page rather than only to the wrapper around the manuscript key.

### The position label (AAD) — what each field stops

Look back at the bundle. The label glued to the outside has five fields:

```
fileId       = ABC-...                 (which manuscript)
versionId    = 3                       (which version of the manuscript)
chunkIndex   = 5                       (which page number within that version)
chunkCount   = 17                      (how many pages this version has total)
isLastChunk  = false                   (am I the last page?)
```

Five fields, all of them public, all of them **covered by the tamper-check ribbon**. None of them encrypted; the librarian sees them in plain text. But the ribbon can't be re-computed without the manuscript key, so the librarian can't change any of them without breaking the bundle.

Why each field is there — what attack each one stops:

- **`fileId` stops cross-manuscript splicing.** Page 5 of manuscript ABC has `fileId = ABC` baked into its position label. If someone tries to splice it into manuscript XYZ's slot 5, the reader's phone — which knows it's reading manuscript XYZ — recomputes the ribbon expecting `fileId = XYZ`. The recomputed ribbon doesn't match the attached ribbon. The page refuses to open.
- **`versionId` stops version-downgrade attacks.** When you save a new version of a manuscript, the old version's pages can no longer be served back to you and decrypted under the new version's coordinates — `versionId` mismatch breaks the ribbon. An attacker can't quietly hand you stale content while pretending it's the latest.
- **`chunkIndex` stops page reordering.** Page 7 can't be served in slot 5; the index baked into the bundle's label won't match the reader's expectation for slot 5, and the ribbon fails.
- **`chunkCount` stops truncation.** The reader expects 17 pages. If only 15 arrive, every surviving page agrees that `chunkCount = 17`, so the reader knows the librarian (or a man-in-the-middle) dropped some pages.
- **`isLastChunk` stops append attacks.** The current last page is sealed with `isLastChunk = true`. If someone appends a forged page after it, the original last page still claims to be the last — and a forged "new last" page can't be sealed properly because the attacker doesn't have the manuscript key to compute its ribbon. The reader either sees the original truncated set (with the original last page intact and verifiable) or notices the count mismatch.

Three properties to notice:

1. **The position label is public.** The librarian (and anyone watching the network) can read it. That's fine — it's metadata about where the page belongs, not a secret.
2. **The position label is reconstructible by the reader.** The phone knows the `fileId` it asked for, the `versionId` of the response, the `chunkIndex` of the slot it's downloading, and the `chunkCount` from the file's metadata. So the reader can recompute the expected position label locally and compare against what's on the bundle — no need to trust anything the server claims.
3. **The label and the ribbon are inseparable.** AES-GCM is a single primitive that handles encryption of the writing, integrity of the writing, AND integrity of the position label — all in one operation, all verified by the same ribbon. There's no separate "and now check the metadata" step that could be skipped.

### Upload flow

For a 12 MB manuscript, split into three pages of ≤5 MB:

1. **[Phone]** Open an upload session: `POST /uploads { fileId, versionId, totalSize, chunkCount }`. Server creates an `UploadSession` row and returns a session token.
2. **[Phone] For each chunk i ∈ {0, 1, 2}:**
   - Compute nonce: `nonce_i = HKDF(masterKey, fileId ‖ versionId ‖ i)[0..12]`.
   - Compute AAD: `AAD_i = fileId ‖ versionId ‖ i ‖ 3 ‖ (i == 2)`.
   - Encrypt: `(ct_i, tag_i) = AES-GCM(masterKey, nonce_i, AAD_i, plaintext_i)`.
   - Upload envelope `nonce_i ‖ ct_i ‖ tag_i` to `PUT /uploads/{session}/chunks/{i}`. Include `X-Chunk-Checksum: SHA-256(envelope)` for integrity-on-the-wire.
3. **[Server]** For each chunk: validate envelope size and checksum, store the bytes in S3, record the `partETag` in the `UploadSession`. Server **never decrypts** — it sees opaque bytes, validates only the envelope size and the checksum.
4. **[Phone]** Finalize: `POST /uploads/{session}/complete`. Server marks the `Content` row as the latest version, makes it visible.

If any chunk upload fails, the phone retries that chunk alone with the same nonce (it's deterministic from the coordinates) — no need to restart the whole file. Sequential ordering, optimistic concurrency control, partETag bookkeeping — all unchanged from the existing chunked-upload flow.

### Download flow

The actual download is two short HTTP exchanges with the server, then the bytes come straight from S3 via Range requests against a single signed URL:

1. **[Phone]** `GET /api/v1/files/{id}` → server returns the manuscript's metadata, including `plaintextSize`, `chunkSize`, and `chunkCount`. The phone now has everything it needs to compute byte offsets for each page.
2. **[Phone]** `GET /api/v1/files/{id}/download` → server returns a single short-lived **`DownloadDto { downloadUrl, expiresAt }`**. The `downloadUrl` is a signed URL pointing at the **assembled** S3 object at the canonical key `{ownerId}/{contentItemId}/{versionId}/{fileName}`. **One URL for the whole manuscript**, not N.
3. **[Phone] For each page i ∈ {0..chunkCount−1}:**
   - Compute the byte offset of page i inside the volume: `offset_i = i * (chunkSize + 28)` (28 B is the per-page envelope overhead — 12 B stamp + 16 B ribbon).
   - Issue an HTTP `GET` against the signed URL with `Range: bytes={offset_i}-{offset_i + chunkSize + 27}`. S3 returns `206 Partial Content` with exactly this page's envelope bytes. **The server is not in the byte path** — the signed URL goes straight to S3, and `Range` isn't part of the SigV4-signed headers, so it passes through transparently.
   - Recompute AAD locally (the phone knows `fileId`, `versionId`, `chunkIndex = i`, `chunkCount`).
   - `plaintext_i = AES-GCM-decrypt(masterKey, nonce_i, AAD_i, ct_i, tag_i)`. If the ribbon fails verification → throw, refuse the manuscript.
4. **[Phone]** Reassemble plaintext pages in order. Done.

Random-access reads (e.g., video seeks) work the same way — the phone just issues Range fetches for the specific pages that cover the requested byte range, not the whole file. Resumability and parallelism work too: the phone can issue multiple Range fetches concurrently, retry any that fail in isolation, and never re-download bytes it already has.

### One signed URL + N Range requests, not N signed URLs

A natural alternative would be: the librarian hands you N separate pickup tickets, one per page, each signed individually, with each page stored as its own item on the shelf. Some products do exactly that (Proton Drive, Filen). Foldio explicitly chose the **one-URL** model. The reasoning has two layers — first a storage-shape decision, then an access-shape decision that follows from it.

#### Layer 1 — one S3 object per version, not N objects per chunk

This is the load-bearing choice. The chunks exist on the wire (during upload and download), but on disk they're **concatenated into a single S3 object** at the canonical key `{ownerId}/{contentItemId}/{versionId}/{fileName}`. The reasons are operational, not aesthetic:

- **Atomic versioning.** A version IS the S3 object. Either it exists completely or it doesn't. With N objects per version, a half-uploaded version leaves some chunks present and others missing — and "is this version complete?" becomes a check across N objects (with the attendant race conditions and consistency questions) instead of a single existence check.
- **Predictable S3 cost.** S3 charges per request and per object. With `chunkCount` potentially in the hundreds for large files, the N-per-chunk model multiplies your PUT/GET request bill by that factor and creates an **"object explosion"** — even a tiny file with 3 chunks becomes 3 S3 objects, each tracked, each billed, each lifecycled. One object per version keeps storage and request costs flat with file size, not with chunk count.
- **Simpler lifecycle and cleanup.** S3 lifecycle policies (expiry, Glacier transition, replication) operate on objects. One object per version = one policy decision per version, one DELETE call to remove a version atomically. Many objects per version = N-times-the-policy churn and partial-failure questions ("what if 14 of 17 chunk deletes succeeded and 3 failed — is the version gone or not?").
- **Native fit with S3 multipart upload.** S3's own multipart upload API takes N uploaded parts and **concatenates them into one final object** on `CompleteMultipartUpload`. So "chunked on the wire, single object on disk" isn't a custom assembly step we invented — it's the natural shape S3 already offers, and we're just using it.
- **Simpler observability.** `LIST {ownerId}/` returns one entry per version, not chunkCount × versions. Access logs, request tracing, CloudWatch metrics all key off a single object identifier per version. Debugging "what happened to that file?" doesn't mean cross-referencing N entries.

#### Layer 2 — one signed URL per download

Once you've made the layer-1 choice, the access decision almost falls out by itself:

- **Cryptographic chunking, not storage chunking.** The "pages" exist as N concatenated AEAD envelopes inside the single S3 object. Byte offsets are **deterministic** (`offset_i = i × (chunkSize + 28)`), so the client can address any page with a Range request — no extra metadata, no manifest of URLs to fetch first.
- **Cheaper to sign.** One signing operation per download, not N. At scale (large vaults, many concurrent users), N-fold signing cost compounds fast — both in CPU and in the size of any signing-throughput limits the upstream KMS imposes.
- **Simpler client.** One URL to track, one expiry to honor, no manifest of URLs to validate or reconcile when one URL expires mid-read.
- **Same streaming / seek / resume properties.** Range requests already give the client everything multi-URL would: parallel fetches, partial reads, individual retries, byte-precise random access (handy for video seeks). You don't need N URLs to get N-way concurrency — you need N concurrent Range requests against the same URL.
- **Server stays out of the byte path.** Once the phone has the signed URL, it talks directly to S3. The server isn't a bandwidth bottleneck for downloads — it only signs the URL once and is done. Doubly true because `Range` isn't part of the SigV4-signed headers, so it passes through transparently and the same signed URL can serve any chunk.

#### In library terms

The manuscript sits on the shelf as **one bound volume**, not as N loose pages in N separate pigeonholes. When you ask for it, the librarian gives you a single pickup ticket good for the whole volume. You walk to the shelf yourself and read just the pages you need, by their position numbers in the binding (the `Range` header). The librarian doesn't carry pages back and forth — they only tell you which shelf to go to and grant you permission to read.

A library that kept each page in its own pigeonhole would have to: reshelve N times when you saved a new version, track N items every time you wanted to know if your manuscript was complete, charge you N storage slots per manuscript, and hand you N separate pickup tickets every time you wanted to read. The bound-volume design avoids all of that, at the cost of asking you (the reader) to know how to find page 5 inside the binding by counting offsets — which the manuscript metadata makes mechanical.

The trade-off in one sentence: **you accept a slightly more clever client (one that knows how to compute byte offsets and issue Range requests) in exchange for simpler storage, simpler signing, simpler lifecycle, and the server staying out of the byte path**. Foldio picks the clever-client side.

### Why this works at scale

| Concern | How the design handles it |
|---|---|
| Nonce collision under one masterKey | HKDF with 256-bit key gives ~2⁴⁸ chunks of headroom (~1.4 billion TB). |
| Reordering / splicing pages between manuscripts | AAD binds each chunk to its `(fileId, versionId, chunkIndex, chunkCount, isLastChunk)`. GCM tag fails if any of those are forged. |
| Truncation (dropping the last page) | `chunkCount` in the AAD; phone notices `chunkCount = 17` but only 15 arrived. |
| Partial upload failures | Per-chunk envelopes are independently retryable. Same coordinates → same nonce → re-encrypt produces the same envelope. |
| Server tampering with bytes | Per-chunk GCM tag covers ciphertext + AAD. Any mutation invalidates the tag; phone rejects. |
| Network corruption | `X-Chunk-Checksum` (SHA-256 of the envelope) catches transit corruption before it hits S3. |

### What the librarian sees

For each sealed page on the shelves: 12 bytes of nonce, the ciphertext (plaintext-sized), 16 bytes of tag, and the position tag (AAD — `fileId`, `versionId`, `chunkIndex`, `chunkCount`, `isLastChunk`). The librarian can sort, count, list, and serve these bytes. The librarian **cannot** decrypt them and **cannot** mutate them without you noticing.

---

## 11. The decision — single manuscript key vs personal keys per file

When designing the per-chunk encryption, two architectures were on the table. Both work; they differ in how `masterKey` rotation would behave if it were ever needed.

### Option A — personal key per manuscript (per-file DEKs)

Give each manuscript its own **personal little key** (a "DEK" — *data-encryption key*), 32 fresh random bytes generated at the moment that manuscript is first sealed. Strap a **small attached lockbox** (`wrappedDEK`) to the manuscript's cover, holding that personal key. The manuscript key (`masterKey`) no longer seals manuscripts — its only job is to wrap and unwrap these small attached lockboxes. To read manuscript A: open A's small lockbox with the manuscript key → take out personal key A → unseal manuscript A's pages with it.

```
manuscript key (masterKey)
   │
   ├─ unwraps small attached lockbox of A → personal key A → unseals A
   ├─ unwraps small attached lockbox of B → personal key B → unseals B
   └─ unwraps small attached lockbox of C → personal key C → unseals C
```

**Why people reach for this design:** if you ever need to rotate the manuscript key (suspected compromise), you don't touch a single sealed page. You just walk down the shelves, open each small attached lockbox with the old manuscript key, drop the personal key back inside, lock with the new manuscript key. 60 bytes per file, kilobytes of work for a 100 GB vault.

**Why we did not adopt it:**

- **More moving parts.** A new `wrapped_dek` column per file, a `key_version` flag for migration, validation logic, an upgrade path for existing files. More schema, more code, more tests.
- **A new attack surface: salt substitution.** The original spec considered storing a separate per-key salt and using `HKDF(perKeySalt, ...)` to derive things. The server holds the salt; if an attacker ever managed to substitute it (e.g., by editing the database), they could tamper with derived keys in ways the client wouldn't detect. The DEK design doesn't require this exact pattern, but every additional server-stored secret expands the attack surface.
- **DEK substitution.** Even without salts, the wrappedDEK is a server-stored value. An attacker with database access could, in principle, swap your wrappedDEK for one they control (or one from another user) — the server would happily serve it back, and the client would unwrap a key it didn't choose. AAD on the wrapping protects against accidents but not against an attacker who can also forge AAD.
- **Cheap rotation isn't a current product requirement.** The design assumes the masterKey doesn't change; the only scenario that needs rotation is suspected compromise, and the operational answer in that case (delete-and-restart) is acceptable for the threat model.

### Option B — single manuscript key + HKDF-derived per-chunk nonces (CHOSEN)

Keep the manuscript key as the **direct seal** for every page. Get per-chunk uniqueness not from per-file DEKs but from the **HKDF-derived nonce** described in Section 10:

```
nonce = HKDF-SHA-256(masterKey, info = fileId ‖ versionId ‖ chunkIndex)[0..12]
```

The manuscript key serves as **both the encryption key AND the HKDF input key material**. There is no per-file DEK, no per-key salt, nothing extra for the server to store or potentially substitute.

**Why this wins for foldio:**

- **No server-side salt or DEK storage** → no salt-substitution attack vector, no DEK-substitution attack vector. The HKDF input material (the manuscript key) **never leaves the client**, so the server cannot tamper with it.
- **Simpler.** One secret in the user's account, not two. Fewer columns, fewer migrations, fewer edge cases.
- **Massive nonce headroom.** HKDF with a 256-bit masterKey supports ~2⁴⁸ chunks per user — about 1.4 billion terabytes — before collision risk becomes real. Foldio's per-user quota is nowhere near that limit.
- **Backend stays a smart byte-passthrough.** The `PUT /chunks/{index}` flow is identical to the pre-encryption design; the client just sends an encrypted envelope instead of plaintext. The `X-Chunk-Checksum` becomes the SHA-256 of the envelope. `UploadSession.partEtags`, sequential ordering, optimistic concurrency control — all unchanged.

**What we accepted in the trade:**

- **`masterKey` rotation remains expensive.** If we ever do need to rotate it, we'd have to download every chunk, decrypt with the old key, re-encrypt with the new key, re-upload. Hours, gigabytes of traffic, brittle atomicity. The product's stance is that rotation isn't a supported user-facing flow; suspected compromise → delete and start fresh.
- **No per-file blast-radius reduction.** A leaked masterKey exposes everything, not just one file. Mitigated by the fact that the masterKey never leaves the client's RAM.

### In library terms

We considered two designs:

- **Personal-key design:** every manuscript carries its own small attached lockbox, sealed with a personal little key inside. The manuscript key only opens those small lockboxes; it never seals a manuscript directly. Cheap rotation, more moving parts, more ways for the librarian (or a thief in the librarian's drawer) to swap things behind your back.
- **Single-key design (chosen):** the manuscript key seals every page directly. The unique sealing pattern for each page is **woven on the spot** from the manuscript key + the page's coordinates (which manuscript, which version, which page number). Nothing extra for the librarian to hold, nothing for them to swap, nothing for a thief to substitute. Simpler, fewer parts, smaller attack surface — at the cost that replacing the manuscript key would require resealing every page (which we accept, because we don't ship that flow).

### Summary

> **Original implementation: single `masterKey` + HKDF-derived per-chunk nonces.** One secret, never rotated, derives both the lockbox combination (KEK) at sign-in time and a unique nonce per page at write time. Server never sees the masterKey or any derived key — only opaque envelopes. The architecture trades cheap rotation (which we don't need) for a smaller attack surface and a simpler implementation (which we do need).

> ⚠️ **Superseded as of 2026-06-01.** The §11 design assumes envelope identity (`fileId`, `versionId`) lives **inside the chunk AAD**, which makes the ciphertext bytes refuse to decrypt under a different envelope. That property is what made server-side **restore** and a future **copy file** impossible under zero-knowledge — the server cannot move ciphertext from one (fileId, versionId) to another without breaking the AAD check on the client. Issue [#185](https://github.com/PL-Coding-GmbH/Foldio/issues/185) surfaced this concretely during the file-versioning device-test sweep. The successor design — **per-version DEK** — keeps the §11 attack-surface concerns front-of-mind while moving envelope identity out of the chunk AAD into a small wrapped-key blob that the server can carry alongside the ciphertext. See [§14 "The per-version DEK pivot"](#14-the-per-version-dek-pivot).

---

## 12. Field reference card

| Field | Where it lives | TTL | Sent over wire? | Encrypted at rest? |
|---|---|---|---|---|
| `password` | RAM, briefly during recipe | seconds | never | n/a |
| `salt` (16 B) | RAM + server `users` row + phone disk | account life | yes (in `/auth/params` response, `/auth/register` request) | no — public |
| `kdf*` params | server `users` row, app config | account life | yes | no — public |
| `KEK` (32 B) | RAM, briefly | seconds | never | n/a |
| `authKey` (32 B) | RAM, briefly | seconds | yes (at register/login/password-change) | n/a |
| `authKeyHash` (64 hex) | server `users` row | account life | never | no — already a hash |
| `masterKey` (32 B) | RAM, full session | session | never | n/a |
| `wrappedMasterKey` (60 B) | server `users` row + phone disk (Keystore-protected) | account life | yes | no on server (already AES-GCM ciphertext); yes on phone (Keystore wraps it) |
| `accessToken` (JWT) | phone disk + RAM | 2 h | yes (every request) | yes on phone (Keystore) |
| `refreshToken` (JWT) | phone disk | 7 d (sliding) | yes (refresh requests) | yes on phone (Keystore) |
| chunk envelope `[nonce ‖ ct ‖ tag]` | server S3 + briefly in phone RAM during read/write | content life | yes | no on server (already ciphertext) |
| **per-version DEK (32 B)** *(spec 019 / §14)* | RAM only — fresh per upload, unwrapped only during decrypt of one version | upload window / file-open window | never | n/a |
| **`wrappedDek` (~60 B base64)** *(spec 019 / §14)* | server `file_versions` row + briefly in phone RAM during read/write | content life | yes (as JSON field on initiate request + every version read) | no on server (already AES-GCM ciphertext) |
| chunk AAD | post-§14: derived on both sides from `(chunkIndex, chunkCount, isLastChunk)` only — chunk position. Pre-§14 (§11 design, no longer used for new uploads): `(fileId, versionId, chunkIndex, chunkCount, isLastChunk)`. | content life | yes (as request fields, not as opaque bytes) | no — public metadata |

---

## 13. Notes on storage and Android architecture

**On the server:** the `users` table stores `(email, authKeyHash, salt, kdf*, wrappedMasterKey, ...)`. The `file_versions` table tracks each manuscript's `chunkCount`, `versionId`, and (per spec 019 / §14) a `wrapped_dek` column — base64 AES-GCM ciphertext of that version's per-version DEK under the user's masterKey. The actual chunk envelopes live in S3, addressed by `(fileId, versionId, chunkIndex)`. Server-side encryption-at-rest (S3 SSE) is layered on top of the client-side encryption — defense in depth.

Because envelope identity now rides in `wrapped_dek` rather than in the chunk AAD, the server can **byte-copy `(ciphertext + wrapped_dek)` from one version row to another** — that is exactly what `POST /content-items/.../restore` and the new `POST /files/{id}/copy` endpoints do. The server never sees the unwrapped DEK or any plaintext. See [API reference §6 Versions](backend-api/06-versions.md) and [§3 Files & Folders](backend-api/03-items.md).

**On the phone:** the masterKey lives in `CryptoSession` — an in-memory holder that is wiped on app exit, screen-off timeout (configurable), or explicit logout. It is never written to disk in plaintext. The `wrappedMasterKey`, `salt`, `accessToken`, and `refreshToken` are persisted to **DataStore as AES-GCM ciphertext, where the wrapping key is held inside the Android Keystore** — hardware-backed via StrongBox / TEE where the device supports it, and never returned as raw bytes (only as an opaque key reference that performs encrypt/decrypt). (`androidx.security.crypto.EncryptedSharedPreferences`, the older convenience API for this pattern, was deprecated in 2024; the recommended approach is to interact with the Keystore directly.)

**Local DB:** the phone's local cache (file metadata, paths, listing) sits in a SQLCipher-encrypted SQLite database. The SQLCipher passphrase lives in the OS keystore. So device theft doesn't immediately expose the local cache.

**What the threat model still leaves visible to the server:** filenames and folder structure are stored unencrypted on the server (in plaintext columns) so the server can support search, listing, and sort queries. Content is fully zero-knowledge; **metadata is not**. Whether to close that gap (encrypted filenames + client-side or blind-indexed search) is a separate scoping decision.

---

## 14. The per-version DEK pivot

*Added 2026-06-01. Spec 019 / [ADR-023](decisions/023-per-version-dek-envelope-encryption.md). Supersedes §11's "Option B is final" claim.*

§11 chose **Option B — single `masterKey` + HKDF-derived per-chunk nonces** over **Option A — per-file DEKs**, on the grounds that Option A introduced more moving parts and two new server-side-substitution attack vectors. That choice was sound under the constraints of the time: the product had no need for server-side restore or server-side copy, and the "manuscript key seals every page directly" picture was simpler to implement and audit.

The constraints changed during the file-versioning device-test sweep. Issue [#185](https://github.com/PL-Coding-GmbH/Foldio/issues/185) surfaced that the backend's `POST /restore` endpoint — which byte-copies ciphertext from a source version to a new version row — cannot work under Option B. The chunk AAD includes `(fileId, versionId, chunkIndex)`, so the ciphertext bytes are sealed against the source's `versionId`. When the client downloads the restored version and tries to decrypt with AAD derived from the new `versionId`, the AEAD tag check fails. Restore would corrupt every file it touched. The same blocker rules out a future server-side `POST /copy` endpoint.

Two paths forward:

1. **Make the client re-encrypt.** Restore becomes "client downloads source, decrypts, re-encrypts under the new envelope identity, uploads via the regular upload flow." Same for copy. Multi-second per restore on large files, megabytes of unnecessary network traffic, and a 1-week client implementation that has to thread the master key through new code paths.
2. **Move envelope identity out of the chunk AAD.** Reduce the chunk AAD to chunk-position only and carry envelope identity in a **wrapped per-version key** that travels alongside the ciphertext on the wire. Server-side byte-copy of `(ciphertext + wrappedDek)` is then correct under zero-knowledge: the source's AEAD tags remain valid on the new row because the same DEK still decrypts them.

We picked option 2. It's the standard envelope-encryption pattern — the same one Bitwarden's Cipher Keys, Tresorit's per-file DEK, and every cloud KMS-style system use. As a side effect it also resolves AES-GCM 2³² operations-per-key hygiene (each DEK protects one version only, vastly under the ceiling) and makes future masterKey rotation tractable (rotate the KEK, re-wrap the wrappedDeks; no chunks touched).

### What changes in the picture

| Aspect | §10/§11 design (pre-2026-06-01) | §14 design (current — spec 019 / ADR-023) |
|---|---|---|
| **Chunk encryption key** | masterKey directly | a fresh random 32-byte **per-version DEK** |
| **Chunk nonce/AAD** | nonce via `HKDF-SHA-256(masterKey, fileId ‖ versionId ‖ chunkIndex)`; AAD `(fileId, versionId, chunkIndex, chunkCount, isLastChunk)` | nonce per chunk (random per chunk under the DEK); AAD `(chunkIndex, chunkCount, isLastChunk)` — chunk **position only** |
| **masterKey's role** | direct content key + KEK at sign-in time | **KEK only** — wraps the DEK at upload, unwraps it at decrypt; never seals chunks |
| **New wire field** | none | `wrappedDek` on `/uploads/initiate` (request) and on every version-read DTO (response) |
| **Envelope identity** | baked into ciphertext bytes via the AAD | carried in `wrappedDek` (server-stored metadata) |
| **Server-side ciphertext copy** | broken under ZK | **correct** — copy `(ciphertext + wrappedDek)` together |
| **Restore semantics** | broken (#185) | one sync API call; server byte-copies bytes + wrappedDek |
| **Copy file semantics** | impossible without client re-encrypt | one sync API call (file) / one async batch (folder) |

### The library metaphor, updated

Every manuscript still lives in its sealed envelopes on the shelves. What changes is **how the envelopes are sealed**.

In the §10/§11 design, the librarian's recipe was: "Look up which manuscript and which version and which page this envelope belongs to. Weave a unique sealing pattern (the nonce) on the spot from the manuscript key + those coordinates. Seal the page." The sealing pattern was bound to the coordinates — move the envelope to a different position and the seal becomes invalid.

In the §14 design, every **version** of every manuscript gets a **small attached key** (the DEK — 32 random bytes, brand new per version). The librarian still seals envelopes with AES-GCM, but the key in the seal is the **small attached key**, not the manuscript key. The small key itself is locked away in a **small attached lockbox** (`wrappedDek`) bolted to the version's metadata card, and that lockbox uses the manuscript key. Sealing pattern is now bound to **the page number only** — not to which manuscript or version it belongs to.

Result: the librarian can lift an entire version's worth of sealed envelopes + its small attached lockbox and bolt them onto a new metadata card (a different fileId/versionId) without breaking any seal. You walk up later, dial the lockbox open with your manuscript key, take out the small attached key, and read the pages exactly as before. This is the **restore** and **copy** operation — server-side, single round trip, no plaintext involved.

### Addressing §11's objections head-on

§11 rejected per-file DEKs for three reasons. §14 is a per-**version** variant of that design and inherits the first concern but neutralizes the other two:

- **"More moving parts."** Yes — one new column server-side (`wrapped_dek`), one new field on initiate + on read DTOs, two new crypto helpers client-side (`wrapDek` / `unwrapDek`), one router on the decrypt path. We accept this trade. The reward is correct restore + copy under ZK (which §11's design cannot deliver), plus AES-GCM ops-per-key hygiene, plus a tractable masterKey rotation path. The 2026-06-01 cost-benefit point sits on a different curve than the 2026-04-10 one.

- **"Salt substitution."** Not applicable. The §14 DEK is **fresh random 32 bytes** generated client-side per upload — there is no per-key server-stored salt and no HKDF derivation on the chunk path. The server cannot tamper with key material it doesn't hold.

- **"DEK substitution."** The wrap intentionally carries **no AAD binding** to `(fileId, versionId)` — that's what makes server-side byte-copy of `wrappedDek` valid on restore + copy. So the defense doesn't live on the wrap's AAD; it lives **downstream at the chunk decrypt step**.

  ```
  wrappedDek = AES-GCM(plaintext = dek, key = masterKey, iv = random12, aad = <empty>)
  ```

  Two substitution scenarios, both caught:

  - **Cross-user swap** (a DB thief takes one user's `wrappedDek` and pastes it into a different user's row). Unwrap fails immediately: the wrap was made under a different masterKey; the AEAD tag check on the wrap rejects it.
  - **Within-user swap** (the same user's `wrappedDek` from row A is pasted onto row B). Unwrap succeeds — the masterKey matches — and produces DEK<sub>A</sub>. The client then attempts to decrypt row B's chunks under DEK<sub>A</sub>; the per-chunk AEAD tag fails because the chunks were sealed under DEK<sub>B</sub>. The user sees a hard integrity failure on row B, not a silent corruption.

  Either way the §11 attack vector is closed — just at a different layer than the original ADR-023 draft claimed. The wrap stays AAD-free so byte-copy works; chunk-level AEAD does the substitution-detection work.

### Rollout shape

Greenfield. The backend's `019-per-version-dek` branch ships against a pre-production server with disposable data, so:

- `wrappedDek` is **required** on `/uploads/initiate` (`@NotBlank`, base64, ≤ 512 chars).
- `wrappedDek` is **non-null** on every version-read DTO.
- The client has a **single decrypt path** — there's no dual-path / legacy fallback against this backend. Every version it reads carries a `wrappedDek`.

If we ever ship this against production data, the rollout grows a dual-path on the client (route by `wrappedDek != null`) and the backend's response shape becomes nullable. That migration is documented in the strategic plan but is not needed for the current rollout.

### Tying back to existing infrastructure

What §14 changes is the **chunk encryption path** and **one wire field**. Everything around it is preserved:

- `wrappedMasterKey` lifecycle (Sections 5–7): unchanged. Login still unwraps the masterKey from `wrappedMasterKey` under the KEK derived from the password.
- KEK derivation, biometric unlock, password change: unchanged.
- Worker-accessible masterKey slot ([ADR-011](decisions/011-worker-accessible-master-key.md)): still needed — now used to **unwrap DEKs on Worker restart** rather than to seal chunks directly.
- Persistent temp cipher store ([ADR-013](decisions/013-persistent-temp-cipher-store.md)): gains one column (`wrapped_dek` alongside the file handle) so a killed-and-resumed upload recovers the same DEK. **Never persists the unwrapped DEK** — only the wrap.
- SAF DocumentsProvider, External Edit, Sync feed, Offline Files, batch upload aggregator, version history UI, navigation, design system: unchanged.

The blast radius is one upload-pipeline change, one download-pipeline change, two new ~10-LOC crypto helpers, and one routing dispatcher.

### Threat-model delta

| Attack | §11 design | §14 design |
|---|---|---|
| Reordering / splicing chunks between versions | Caught — AAD binds chunk to its envelope identity | Caught — each DEK is unique to its version; chunks sealed under DEK A cannot decrypt under DEK B (the chunk AAD authenticates position within the DEK's domain) |
| Reordering / splicing chunks within one version | Caught — AAD has `chunkIndex` + `chunkCount` + `isLastChunk` | Caught — same AAD shape for position |
| Truncation (dropping the last chunk) | Caught — `chunkCount` in AAD | Caught — `chunkCount` in AAD |
| Server tampering with ciphertext bytes | Caught — per-chunk GCM tag | Caught — per-chunk GCM tag |
| Server swapping wrappedDek between rows (same user) | n/a (no DEK in this design) | Caught **downstream** — wrap succeeds at unwrap (no AAD on the wrap; masterKey matches), but the DEK doesn't match the row's ciphertext, so the per-chunk AEAD tag fails at chunk-decrypt time. Hard integrity error, not silent corruption. |
| Server swapping wrappedDek between users | n/a | Caught at unwrap — the wrap was made under a different masterKey; AEAD tag rejects it before any DEK is produced. |
| Server "rotating" wrappedDek to one it controls | n/a | Caught at unwrap — attacker doesn't have the user's masterKey; any wrap they construct fails the tag under the user's KEK. |
| Server-side ciphertext byte-copy (restore + copy) | **Breaks decrypt** — the design's fatal flaw, surfaced by [#185](https://github.com/PL-Coding-GmbH/Foldio/issues/185) | **Permitted by design** — copies `(ciphertext + wrappedDek)` together; both AEAD tags (chunk + wrap) remain valid because nothing about the bytes changes |

### What the librarian sees, post-§14

For each sealed page on the shelves: 12 bytes of nonce, the ciphertext (plaintext-sized), 16 bytes of tag, and the position tag (AAD — `chunkIndex`, `chunkCount`, `isLastChunk`). For each version's metadata card: the small attached lockbox (`wrappedDek`, ~60 bytes of AES-GCM ciphertext sealed under your manuscript key). The librarian can sort, count, list, serve, **and now copy** these bytes. The librarian **still cannot** decrypt them and **still cannot** mutate them without you noticing.

### Summary

> **Current implementation: per-version DEK + masterKey-as-KEK.** Every upload generates a fresh random 32-byte DEK; chunks are encrypted under the DEK with AAD = chunk position only; the DEK is AES-GCM-wrapped under the masterKey and sent as `wrappedDek` (~60 B base64) on `/uploads/initiate`. Every version read returns `wrappedDek` so the client can unwrap and decrypt. Server-side restore and copy become single API calls under zero-knowledge. The masterKey never encrypts content directly anymore; its role is to wrap and unwrap DEKs. Server still sees only public values, one-way hashes, and opaque ciphertext.

---

*End of v5.*
