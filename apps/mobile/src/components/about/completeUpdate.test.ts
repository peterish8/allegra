import { scheduleCompletedInstall } from './completeUpdate';

beforeEach(() => jest.useFakeTimers());
afterEach(() => jest.useRealTimers());

it('waits long enough to show 100% before requesting the installer', () => {
  const install = jest.fn();
  scheduleCompletedInstall(() => true, install);
  jest.advanceTimersByTime(749);
  expect(install).not.toHaveBeenCalled();
  jest.advanceTimersByTime(1);
  expect(install).toHaveBeenCalledTimes(1);
});

it('cancels when the app leaves the foreground and waits again when the completed panel returns', () => {
  const install = jest.fn();
  let active = true;
  const cancel = scheduleCompletedInstall(() => active, install);
  jest.advanceTimersByTime(400);
  active = false;
  cancel();
  jest.advanceTimersByTime(1000);
  expect(install).not.toHaveBeenCalled();
  active = true;
  scheduleCompletedInstall(() => active, install);
  jest.advanceTimersByTime(750);
  expect(install).toHaveBeenCalledTimes(1);
});

it('does not launch after the listener has manually installed or the panel becomes inactive', () => {
  const install = jest.fn();
  scheduleCompletedInstall(() => false, install);
  jest.advanceTimersByTime(750);
  expect(install).not.toHaveBeenCalled();
});
