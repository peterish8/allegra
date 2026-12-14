import { variantsIn } from './variants';

describe('variantsIn', () => {
  it('treats hyphens and spaces the same', () => {
    expect(variantsIn('Kesariya (Sped-Up)')).toEqual(['sped up']);
    expect(variantsIn('Kesariya sped up')).toEqual(['sped up']);
    expect(variantsIn('Kesariya - Lo Fi')).toEqual(['lofi']);
  });

  it('names one version once, however it is spelled', () => {
    expect(variantsIn('Kesariya lofi')).toEqual(['lofi']);
    expect(variantsIn('Kesariya (Lo-Fi)')).toEqual(['lofi']);
    expect(variantsIn('Kesariya speed up')).toEqual(['sped up']);
  });

  it('finds the past tense of a marker', () => {
    expect(variantsIn('Song (Covered by Asha)')).toEqual(['cover']);
  });

  it('finds nothing in a plain title', () => {
    expect(variantsIn('Munbe Vaa')).toEqual([]);
  });
});
