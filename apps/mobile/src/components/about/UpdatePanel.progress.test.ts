import * as fs from 'fs';
import * as path from 'path';

const panel = fs.readFileSync(path.join(__dirname, 'UpdatePanel.tsx'), 'utf8');
const native = fs.readFileSync(path.join(__dirname, '../../../android/app/src/main/java/com/lyricflow/app/modules/AppUpdaterModule.kt'), 'utf8');

it('reports a verified completed download as 100 percent even after WorkManager clears its progress', () => {
  expect(native).toContain('if (state == "ready") 100');
  expect(panel).toContain('Download complete · 100%');
  expect(panel).toContain('percent={ready ? 100 : status.progress}');
});

it('waits for the completed status to render before automatically opening the installer', () => {
  expect(panel).toMatch(/if \(!visible \|\| status.kind !== 'ready' \|\| !autoInstall.current\) return;\s*const timer = setTimeout/);
  expect(panel).toContain('}, Motion.duration.slow);');
  expect(panel).not.toContain("next.kind === 'ready' && autoInstall.current");
});
