# Waves

## Selection

Use Gerstner for controlled local animation, FFT for spectra; avoid independent normals unrelated to displacement.

## Techniques

### Gerstner waves

Sum directional steepness-limited waves with horizontal displacement and analytic normals; check no foldover.

### FFT ocean

Evolve Hermitian spectrum in frequency domain and inverse FFT height/displacement; tile carefully and derive slope.

### Wave dispersion

Set deep-water angular frequency from wave number and gravity, alter for finite depth when relevant; compare crest speed across wavelengths.

## Further reading (optional)

- [Physically Based Rendering, fourth edition](https://pbr-book.org/4ed/contents)
- [NVIDIA GPU Gems series](https://developer.nvidia.com/gpugems/gpugems)
- [SIGGRAPH Advances in Real-Time Rendering courses](https://advances.realtimerendering.com/)
- [Macklin, Müller and Chentanez, XPBD (2016)](https://mmacklin.com/xpbd.pdf)
