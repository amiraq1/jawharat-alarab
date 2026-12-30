# UI/UX Audit

Method: code reading of `App.kt`, `Theme.kt`, `IqdFormatter.kt`. **No screenshots, device run, or layout test was done.** Statements below are from the code, not from observed rendering.

## Current experience

- Language: Arabic only, whole tree forced to RTL (`LocalLayoutDirection provides LayoutDirection.Rtl`). English UI does not exist; adding English would need string resources, which the app does not use yet (all text is hardcoded Arabic).
- Design: Material 3 with a quiet premium palette — charcoal `#171717`, gold `#C69C53`, warm surface `#FAF8F5`, emerald for success, muted stone for secondary text. Prices use the Arabic Iraqi dinar symbol `د.ع` with thousands separators (`65,000 د.ع`).
- Screens: Home (search, category chips, product list), Product detail, Favourites, Cart, Checkout, Orders. Bottom navigation with cart badge.
- Empty states: Cart and Orders show a text message. Search that matches nothing now shows "لا توجد نتائج مطابقة للبحث".

## Changes in this pass

| Issue | Fix | Risk |
|---|---|---|
| Product detail content could clip on small screens; the button used a weighted spacer | Details now scroll in a weighted `Column(verticalScroll)`; the CTA stays pinned | Low; `LazyRow` inside vertical scroll is fine |
| Phone field opened the full keyboard | `KeyboardOptions(keyboardType = KeyboardType.Phone)`, single-line for name and phone | Low |
| Filter with no results left the list blank | Added a no-results message | Low |

## Open UX findings

| ID | Severity | Finding | Recommendation |
|---|---|---|---|
| U1 | Major (launch readiness) | No app icon resource; Android uses the default system icon | Add an adaptive icon with the brand mark; must be done by design |
| U2 | Minor | No quantity selector on product detail; each tap adds 1 | Add a 1–20 stepper limited by stock |
| U3 | Minor | Checkout errors appear only as a snackbar after submit; fields are not highlighted | Add `isError` + supporting text per field |
| U4 | Minor | `GoldAccent` (#C69C53) on white is about 2.4:1 contrast, below WCAG AA 4.5:1 for normal text | Darken to about #8A6A2F for price text, or use charcoal with gold accents elsewhere |
| U5 | Minor | Favourites cards show name and price only; no image, no remove button | Match the home card and add a heart toggle |
| U6 | Minor | Reaching product detail, closing it, and rotating loses the selected product; active tab resets on rotation | Keep tab/product in a rememberSaveable or lifecycle ViewModel |
| U7 | Info | Animations: none. Screen changes are instant switches | Material motion (crossfade/shared axis) can be added later |
| U8 | Info | Sunlight readability: the warm white surface is fine; the gold price is the weakest element | Tie to U4 |

## Responsive behaviour by inspection

- The app is mobile-first. Every screen is a `Column`/`LazyColumn` with `fillMaxWidth`, so tablets and landscape stretch cards to the full width. Content remains usable, but it is not tablet-optimized.
- No hard-coded screen widths; text scales with system font size. Long product names wrap in the card column (`weight(1f)`).
- Turnstile WebView is 96dp high, full width — fits the standard widget.

## Accessibility

- Icon buttons have Arabic `contentDescription`; product images use the product name.
- Text fields: search has a placeholder but no label; checkout fields have labels.
- Touch targets follow Material defaults (48dp).
- Contrast issue U4 is the main accessibility gap.
- No TalkBack, font-scale, or RTL manual test was performed.
