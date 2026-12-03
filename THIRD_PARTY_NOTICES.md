# Third-party notices

Rusty Spotify Companion is derived from [SerafiniJose/rusty](https://github.com/SerafiniJose/rusty), supplied as version 2.8.2. Copyright (c) 2026 SerafiniJose. The upstream MIT license is retained verbatim in [LICENSE](LICENSE). Original documentation is retained for reference in [docs/upstream](docs/upstream).

The Echo Show adaptation was vibe-coded with ChatGPT (OpenAI), with iterative user testing. This disclosure applies to the adaptation, not the original Rusty authors' work.

| Component | Attribution / license |
| --- | --- |
| Rusty | [SerafiniJose/rusty](https://github.com/SerafiniJose/rusty), MIT |
| NCS particle adaptation | [Konsl/spicetify-visualizer](https://github.com/Konsl/spicetify-visualizer), MIT; [retained notice](app/src/main/assets/licenses/spicetify-visualizer.txt) |
| LRCLIB | [LRCLIB](https://lrclib.net/), external lyrics service; lyrics content is not licensed by this repository |
| Hanken Grotesk | [Hanken Grotesk](https://github.com/marcologous/hanken-grotesk), SIL OFL 1.1; [retained notice](app/src/main/assets/OFL.txt) |
| Bricolage Grotesque | [Bricolage Grotesque](https://github.com/ateliertriay/bricolage), SIL OFL 1.1; [license](third-party-licenses/bricolage-OFL.txt) |
| Material Design Icons | [Pictogrammers](https://pictogrammers.com/library/mdi/), Apache 2.0 (icons and fonts); [upstream license notice](third-party-licenses/mdi-LICENSE.txt) |
| sherpa-onnx | [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx), Apache 2.0; inherited vendored AAR; [license](third-party-licenses/sherpa-onnx-LICENSE.txt) |
| ONNX Runtime | [microsoft/onnxruntime](https://github.com/microsoft/onnxruntime), MIT; bundled through sherpa-onnx; [upstream license](https://github.com/microsoft/onnxruntime/blob/main/LICENSE), [upstream third-party notices](https://github.com/microsoft/onnxruntime/blob/main/ThirdPartyNotices.txt) |
| librespot source | [librespot-org/librespot](https://github.com/librespot-org/librespot), MIT; [license](third-party-licenses/librespot-LICENSE.txt); retained upstream source, not used by the Companion playback path |
| AndroidX, Media3, Kotlin, Coil, Material | See project dependency catalog and each upstream license; generally Apache 2.0 |

The original Spotify app is separately obtained and is not bundled. No license to third-party album art, songs or lyrics is granted.

The primary bundled font, icon, sherpa-onnx and librespot licenses have been collected. Before public distribution, verify the complete transitive dependency notices for the precise ONNX Runtime binary bundled in the inherited AAR; the version-specific notices could not be retrieved. This review document is not a certification that the dependency inventory is exhaustive.
