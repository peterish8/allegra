import { CameraView, useCameraPermissions, type BarcodeScanningResult } from 'expo-camera';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { StyleSheet, TextInput, View } from 'react-native';
import QRCode from 'react-native-qrcode-svg';
import { Control, Radius, Signal, Space, Surface, TypeScale } from '../../constants/allegraTheme';
import { formatTransferCode, qrPayload, QR_PREFIX } from '../../services/transfer/transferCrypto';
import { receiveLibrary, sendLibrary, stopSharing, transferErrorCopy, type SentTransfer } from '../../services/transfer/transferClient';
import { Button, Haptics, Sheet, Text } from '../../ui';
import { importSummaryCopy } from '../../utils/backupFormat';
import { Action } from './SettingsKit';

/**
 * Settings rows and sheets for moving the whole library to a new phone with a transfer code
 * (services/transfer). The old phone shows a QR code and the same code as text; the new phone
 * scans it or types it. Rendered inside "Library and data", next to Export and Import.
 */

const KEEP_AWAKE_TAG = 'move-to-new-phone';

const remaining = (until: number, now: number): string => {
  const seconds = Math.max(0, Math.ceil((until - now) / 1000));
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
};

// ─── Old phone ───────────────────────────────────────────────────────────────

type SendState =
  | { step: 'making' }
  | { step: 'ready'; transfer: SentTransfer }
  | { step: 'expired' }
  | { step: 'failed'; message: string };

const SendSheet: React.FC<{ visible: boolean; onClose: () => void }> = ({ visible, onClose }) => {
  const [state, setState] = useState<SendState>({ step: 'making' });
  const [now, setNow] = useState(Date.now());
  const run = useRef(0);

  const make = useCallback(() => {
    const id = ++run.current;
    setState({ step: 'making' });
    sendLibrary()
      .then(transfer => {
        // Closed while it was uploading: take it straight back off the server.
        if (run.current !== id) { void stopSharing(transfer.code); return; }
        Haptics.success();
        setState({ step: 'ready', transfer });
      })
      .catch((error: unknown) => { if (run.current === id) setState({ step: 'failed', message: transferErrorCopy(error) }); });
  }, []);

  useEffect(() => {
    if (visible) make();
    return () => { run.current++; };
  }, [visible, make]);

  const ready = state.step === 'ready' ? state.transfer : null;

  // Tick the countdown, keep the screen on while the code is showing, and stop when time is up.
  useEffect(() => {
    if (!visible || !ready) return;
    activateKeepAwakeAsync(KEEP_AWAKE_TAG).catch(() => undefined);
    setNow(Date.now());
    const timer = setInterval(() => {
      const t = Date.now();
      setNow(t);
      if (t >= ready.showUntilMs) setState({ step: 'expired' });
    }, 1000);
    return () => {
      clearInterval(timer);
      deactivateKeepAwake(KEEP_AWAKE_TAG).catch(() => undefined);
    };
  }, [visible, ready]);

  // Closing the sheet takes the backup off the server straight away instead of waiting out the ten minutes.
  const close = useCallback(() => {
    if (ready) void stopSharing(ready.code);
    run.current++;
    onClose();
  }, [ready, onClose]);

  return (
    <Sheet visible={visible} onClose={close} title="Move to a new phone" tall>
      <View style={styles.body}>
        {state.step === 'making' ? (
          <Text variant="secondary" tone="secondary" align="center">Locking up your library…</Text>
        ) : null}

        {ready ? (
          <>
            <View style={styles.qr} accessible accessibilityLabel="Transfer QR code">
              <QRCode value={qrPayload(ready.code)} size={200} color={Signal.waveInk} backgroundColor={Signal.wave} quietZone={12} ecl="M" />
            </View>
            <Text variant="title" align="center" tabular selectable accessibilityLabel={`Code ${ready.code.split('').join(' ')}`}>
              {formatTransferCode(ready.code)}
            </Text>
            <Text variant="secondary" tone="secondary" align="center">
              On your new phone, open LuvLyrics, go to Settings and tap Get library from old phone. Scan this, or type the code.
            </Text>
            <Text variant="caption" tone="muted" align="center">
              Works for {remaining(ready.showUntilMs, now)} more, and only once. Keep this open until the new phone says it is done. This code unlocks your library, so do not share it.
            </Text>
            <Button label="Done" variant="primary" block onPress={close} />
          </>
        ) : null}

        {state.step === 'expired' ? (
          <>
            <Text variant="secondary" tone="secondary" align="center">That code has run out. Make a new one when your new phone is ready.</Text>
            <Button label="Make a new code" variant="primary" block onPress={make} />
          </>
        ) : null}

        {state.step === 'failed' ? (
          <>
            <Text variant="secondary" tone="danger" align="center">{state.message}</Text>
            <Button label="Try again" variant="primary" block onPress={make} />
          </>
        ) : null}
      </View>
    </Sheet>
  );
};

// ─── New phone ───────────────────────────────────────────────────────────────

type ReceiveState =
  | { step: 'idle'; note?: string }
  | { step: 'working' }
  | { step: 'done'; message: string };

const ReceiveSheet: React.FC<{ visible: boolean; onClose: () => void; onImported: () => Promise<void> }> = ({ visible, onClose, onImported }) => {
  const [permission, requestPermission] = useCameraPermissions();
  const [scanning, setScanning] = useState(false);
  const [typed, setTyped] = useState('');
  const [state, setState] = useState<ReceiveState>({ step: 'idle' });
  const busy = useRef(false);

  // A receive keeps running if the sheet is closed (its code is already used up), so reopening
  // shows it still working rather than starting a second one that the first could overwrite.
  useEffect(() => {
    if (!visible) return;
    setScanning(false);
    setTyped('');
    setState(busy.current ? { step: 'working' } : { step: 'idle' });
  }, [visible]);

  const receive = useCallback(async (input: string) => {
    if (busy.current) return;
    busy.current = true;
    setScanning(false);
    setState({ step: 'working' });
    try {
      const summary = await receiveLibrary(input);
      await onImported();
      Haptics.success();
      setState({ step: 'done', message: importSummaryCopy(summary) });
    } catch (error) {
      setState({ step: 'idle', note: transferErrorCopy(error) });
    } finally {
      busy.current = false;
    }
  }, [onImported]);

  const startScan = useCallback(async () => {
    const granted = permission?.granted || (await requestPermission()).granted;
    if (granted) setScanning(true);
    else setState({ step: 'idle', note: 'LuvLyrics needs the camera to scan. You can type the code instead.' });
  }, [permission, requestPermission]);

  // Only LuvLyrics transfer QR codes are read; any other QR code is ignored.
  const onScanned = useCallback((result: BarcodeScanningResult) => {
    if (result.data.startsWith(QR_PREFIX)) void receive(result.data);
  }, [receive]);

  return (
    <Sheet visible={visible} onClose={onClose} title="Get library from old phone" tall keyboard>
      <View style={styles.body}>
        {state.step === 'done' ? (
          <>
            <Text variant="secondary" align="center">{state.message}</Text>
            <Button label="Done" variant="primary" block onPress={onClose} />
          </>
        ) : state.step === 'working' ? (
          <Text variant="secondary" tone="secondary" align="center">Bringing your library over…</Text>
        ) : (
          <>
            <Text variant="secondary" tone="secondary" align="center">
              On your old phone, go to Settings and tap Move to a new phone. Then scan its code here. Songs already on this phone stay as they are.
            </Text>
            {scanning ? (
              <View style={styles.camera}>
                <CameraView style={StyleSheet.absoluteFill} facing="back" barcodeScannerSettings={{ barcodeTypes: ['qr'] }} onBarcodeScanned={onScanned} />
              </View>
            ) : (
              <Button label="Scan the code" icon="qr-code-outline" variant="primary" block onPress={() => { void startScan(); }} />
            )}
            <TextInput
              value={typed}
              onChangeText={setTyped}
              placeholder="Or type the code: XXXX-XXXX-XXXX-XXXX"
              placeholderTextColor={Signal.inkFaint}
              autoCapitalize="characters"
              autoCorrect={false}
              autoComplete="off"
              maxLength={40}
              selectionColor={Signal.wave}
              style={styles.input}
              accessibilityLabel="Transfer code"
              onSubmitEditing={() => { if (typed.trim()) void receive(typed); }}
            />
            <Button label="Get my library" block disabled={!typed.trim()} onPress={() => { void receive(typed); }} />
            {state.note ? <Text variant="secondary" tone="danger" align="center">{state.note}</Text> : null}
          </>
        )}
      </View>
    </Sheet>
  );
};

// ─── Rows ────────────────────────────────────────────────────────────────────

const MoveToNewPhone: React.FC<{ onImported: () => Promise<void> }> = ({ onImported }) => {
  const [open, setOpen] = useState<'send' | 'receive' | null>(null);
  const close = useCallback(() => setOpen(null), []);
  return (
    <>
      <Action label="Move to a new phone" hint="Show a code, scan it on the new phone. No account or file needed." onPress={() => setOpen('send')} />
      <Action label="Get library from old phone" hint="Scan or type the code your old phone shows." onPress={() => setOpen('receive')} />
      <SendSheet visible={open === 'send'} onClose={close} />
      <ReceiveSheet visible={open === 'receive'} onClose={close} onImported={onImported} />
    </>
  );
};

export default MoveToNewPhone;

const styles = StyleSheet.create({
  body: {
    gap: Space.md,
    paddingHorizontal: Space.md,
    paddingBottom: Space.lg,
  },
  qr: {
    alignSelf: 'center',
    padding: Space.xs,
    borderRadius: Radius.panel,
    backgroundColor: Signal.wave,
  },
  camera: {
    height: 260,
    borderRadius: Radius.panel,
    overflow: 'hidden',
    backgroundColor: Surface.deep,
  },
  input: {
    minHeight: Control.target,
    paddingHorizontal: 14,
    borderRadius: Radius.control,
    color: Signal.ink,
    fontSize: TypeScale.body,
    backgroundColor: Surface.control,
    textAlign: 'center',
  },
});
