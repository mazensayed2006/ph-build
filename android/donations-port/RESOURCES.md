# Resources the donations port brings

All 111 resource files from their `lib/donations/src/main/res`, byte identical to theirs, in
**`android/donations-res/`** — a directory of its own, so the Google Pay artwork can be dropped at
wiring without touching `android/res`. Their qualifier directories are kept as they are: 77
directories, 64 XML drawables, 40 nine-patch PNGs, one layout, two color files and one strings file.

The only file in the port that reads any of it is `DonateWithGooglePayButton.kt`, and it reads four
keys. Everything else belongs to their XML button (`layout/donate_with_googlepay_button.xml`), which
no Kotlin file in the module references — it is the layout the compose button was written to match.

## What it is, by type

| type | files | what |
| --- | --- | --- |
| drawable `donate_with_googlepay_button_content.xml` | 64 | the Google Pay wordmark artwork: default, `-night`, and 31 locales in both light and night |
| drawable `googlepay_button_*.9.png` | 40 | the button's nine-patch backgrounds: five densities, plus `-night` for the two shadowless and normal backgrounds |
| drawable `googlepay_button_overlay.xml` | 2 | the disabled-state overlay selector, default and night |
| drawable `donate_with_google_pay_rounded_background.xml` | 1 | the layout's rounded black/white background |
| layout `donate_with_googlepay_button.xml` | 1 | their XML Google Pay button |
| values `colors.xml`, `values-night/colors.xml` | 2 | `donate_with_google_pay_background_color` (black in light, white in night), `donate_with_google_pay_content_overlay` |
| values `googlepay_strings.xml` | 1 | nine Google Pay content descriptions |
| **total** | **111** | |

Locales with their own wordmark: ar, bg, ca, cs, da, de, el, es, et, eu, fi, fr, hr, id, it, ja, ko,
ms, nl, no, pl, pt, ru, sk, sl, sr, sv, th, tr, uk, zh.

## The keys, and who reads them

Read by `DonateWithGooglePayButton.kt`:

| key | type |
| --- | --- |
| `donate_with_google_pay_background_color` | color |
| `donate_with_google_pay_content_overlay` | color |
| `donate_with_googlepay_button_content` | drawable |
| `donate_with_googlepay_button_content_description` | string |

Read by the layout only, not by any Kotlin file here:

| key | type |
| --- | --- |
| `donate_with_google_pay_rounded_background` | drawable |
| `googlepay_button_overlay` | drawable |
| `googlepay_button_background_image`, `..._focused`, `..._pressed` | drawable (nine-patch, 5 densities + night) |
| `googlepay_button_no_shadow_background_image`, `..._focused`, `..._pressed` | drawable (nine-patch, 5 densities + night) |
| `googlepay_button_content_description`, `buy_with_googlepay_button_content_description`, `pay_with_googlepay_button_content_description`, `subscribe_with_googlepay_button_content_description`, `book_with_googlepay_button_content_description`, `checkout_with_googlepay_button_content_description`, `order_with_googlepay_button_content_description`, `view_in_googlepay_button_content_description` | string |

## Brand

No key is renamed and no body is changed. None of these strings names their app: the nine
descriptions say "Google Pay", which is the payer's product and has to stay. The one string a person
reads that does name their app is in code, not here — `GooglePayApi.MERCHANT_NAME`, reported in
`PORT-NOTES.md`.

## Duplicates

None. No key above exists anywhere else in this tree: `android/res` and the other resource
directories (`avatar-res`, `bubble-res`, `emoji-res`, `share-res`) carry no `donate_with_google*` or
`googlepay_*` key.

## Deployer step

Add `../donations-res` to `res.srcDirs` if the Google Pay button is wired. If it is not, leave the
directory out: nothing else in the module reads a resource.
