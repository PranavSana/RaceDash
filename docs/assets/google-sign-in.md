# Google sign-in assets

The Account sheet uses Google's unmodified multicolor G and Google Sans Medium
only inside its Google provider button. Other text uses RaceDash's existing type.

- G: [official branding asset](https://developers.google.com/static/identity/images/g-logo.png),
  downloaded 27 October 2026; `res/drawable-nodpi/google_g.png` (200 × 204, RGBA).
  SHA-256: `d1ce9c2af0b10a7333abc99bc706f9a6a199e5b65bf3e3009624f076b8638e6a`.
  Render with `Image` at 20dp using fit scaling; do not tint or reconstruct it.
- Font: Google Sans, weight 500, from the official
  [Google Fonts CSS endpoint](https://fonts.googleapis.com/css?family=Google+Sans:500),
  served as an unmodified TTF by `fonts.gstatic.com`, 27 October 2026.
  SHA-256: `985ca32f95aa19fde56a3e892142c14f61e75a87618de8ed14f7231e27658b53`.
  Its SIL Open Font License is bundled in `assets/licenses/google-sans-OFL.txt`,
  copied from [Google Fonts](https://github.com/google/fonts/blob/main/ofl/googlesans/OFL.txt).
- Button colors, 1dp outline, 10dp icon/label gap and Google Sans 14sp/20sp follow
  [Google's branding guidance](https://developers.google.com/identity/branding-guidelines).
  Light uses white / `#1F1F1F` / `#747775`; dark uses `#131314` / `#E3E3E3` /
  `#8E918F`. The control retains the RD shape and a minimum 48dp touch height.

No authentication, Credential Manager, OAuth, backend or legal-route behavior is
changed by these assets.
