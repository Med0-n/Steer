package ch.scootnav.bridge;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeoutException;

/**
 * Read-only Ninebot session: pairing, telemetry reads and navigation packets.
 * There is deliberately no register write beyond the display navigation stream.
 */
final class NinebotClient {
 interface Wire { void write(byte[] b) throws Exception; byte[] take(long timeoutMs) throws Exception; void close(); }
 interface Log { void line(String s); }
 interface Pairing { void confirmed(byte[] key); }

 private final Wire wire;
 private final Log log;
 private NinebotCrypto crypto = new NinebotCrypto();
 private final int board = 4;
 boolean ready;
 private final ArrayDeque<byte[]> inbox = new ArrayDeque<>();
 private boolean quiet;

 NinebotClient(Wire w, Log l) { wire = w; log = l; }

 private byte[] receive(long timeout) throws Exception {
  if (!inbox.isEmpty()) return inbox.removeFirst();
  byte[] raw = wire.take(timeout);
  if (raw == null) return null;
  try { return crypto.decrypt(raw); }
  catch (SecurityException | IllegalArgumentException e) { log.line("RX ignored: authentication or counter invalid."); return null; }
 }

 void pump() throws Exception {
  while (true) {
   byte[] raw = wire.take(0);
   if (raw == null) break;
   try {
    if (inbox.size() >= 32) inbox.removeFirst();
    inbox.addLast(crypto.decrypt(raw));
   } catch (SecurityException | IllegalArgumentException e) { log.line("Stale RX response ignored."); }
  }
 }

 private void send(int b, int cmd, int index, byte[] data) throws Exception {
  pump();
  if (cmd == 0x5c || cmd == 0x5d) for (byte[] p : inbox)
   if ((p[3] & 255) == b && (p[4] & 255) == 0x3e && (p[5] & 255) == cmd && (p[6] & 255) == 1) return;
  byte[] raw = crypto.encrypt(NinebotCrypto.frame(b, cmd, index, data));
  if (!quiet) log.line(String.format(Locale.ROOT, "TX Board 0x%x / Cmd 0x%x / Index 0x%x · %d o · counter %d", b, cmd, index, raw.length, crypto.counter));
  wire.write(raw);
 }

 private byte[] await(int b, int cmd, int index, long timeout) throws Exception {
  long until = System.nanoTime() + timeout * 1_000_000;
  while (true) {
   long ms = (until - System.nanoTime()) / 1_000_000;
   if (ms <= 0) throw new TimeoutException("No matching response from the scooter.");
   byte[] p = receive(ms);
   if (p == null) continue;
   if ((p[3] & 255) == b && (p[4] & 255) == 0x3e && (p[5] & 255) == cmd && (index < 0 || (p[6] & 255) == index)) {
    if (!quiet) log.line(String.format(Locale.ROOT, "RX Board 0x%x / Cmd 0x%x / Index %d · %d octets", b, cmd, p[6] & 255, p.length - 7));
    return p;
   }
  }
 }

 void authenticate(String name, byte[] stored, Pairing pairing) throws Exception {
  if (name == null || name.isEmpty()) throw new IllegalArgumentException("Missing Bluetooth name. Scan again.");
  byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
  crypto.key(nameBytes, NinebotCrypto.FW);
  send(4, 0x5b, 0, new byte[0]);
  byte[] pre = await(4, 0x5b, -1, 4000);
  if (pre.length != 37) throw new IllegalStateException("PRE_COMM response has unexpected length.");
  crypto.auth = Arrays.copyOfRange(pre, 7, 23);
  byte[] serial = Arrays.copyOfRange(pre, 23, 37);
  crypto.session = true;
  crypto.counter = 1;
  crypto.lastRx = -1;
  log.line("PRE_COMM confirmed. New session.");
  byte[] password = stored;
  boolean fresh = password == null;
  if (fresh) {
   password = new byte[16];
   new SecureRandom().nextBytes(password);
   crypto.key(nameBytes, crypto.auth);
   log.line("Pairing: press the Power button briefly.");
   repeat(0x5c, password, 60000);
   log.line("Power confirmation received.");
  }
  crypto.key(password, crypto.auth);
  log.line("Authenticating session…");
  repeat(0x5d, serial, 10000);
  ready = true;
  if (fresh) pairing.confirmed(password.clone());
  log.line("Encrypted session established.");
 }

 private void repeat(int cmd, byte[] payload, long limit) throws Exception {
  long until = System.nanoTime() + limit * 1_000_000;
  while (System.nanoTime() < until) {
   send(board, cmd, 0, payload);
   long next = System.nanoTime() + 500_000_000L;
   while (System.nanoTime() < next) {
    byte[] p = receive(Math.max(1, (next - System.nanoTime()) / 1_000_000));
    if (p != null && (p[3] & 255) == board && (p[4] & 255) == 0x3e && (p[5] & 255) == cmd && (p[6] & 255) == 1) return;
   }
  }
  throw new TimeoutException(cmd == 0x5c ? "No Power confirmation received." : "Saved pairing was rejected.");
 }

 private void requireReady() { if (!ready) throw new IllegalStateException("Connect the scooter first."); }

 int read(int index) throws Exception {
  requireReady();
  send(0x16, 1, index, new byte[]{2});
  byte[] p = await(0x16, 4, index, 3000);
  if (p.length != 9) throw new IllegalStateException("Register response has wrong length.");
  return (p[7] & 255) | ((p[8] & 255) << 8);
 }

 // ── Display navigation (the only outbound stream this app uses) ──────────
 void startNavigation() throws Exception { requireReady(); send(0x23, 0x71, 0, new byte[]{1}); await(0x23, 0x71, 0, 3000); log.line("Arrow navigation started on TFT."); }
 void stopNavigation() throws Exception { requireReady(); send(0x23, 0x71, 0, new byte[]{0}); await(0x23, 0x71, 0, 3000); log.line("Navigation stopped on TFT."); }


 void guidance(MapsState.Sample sample, int total) throws Exception {
  requireReady();
  if (!sample.valid()) throw new IllegalArgumentException("Incomplete Maps instruction.");
  send(0x23, 0x71, 1, NaviPacket.number(total));
  send(0x23, 0x71, 0x10, NaviPacket.road(sample.currentRoad));
  send(0x23, 0x71, 0x24, NaviPacket.road(sample.road));
  send(0x23, 0x71, 3, NaviPacket.info(sample));
 }

 // ── Read-only telemetry ──────────────────────────────────────────────────
 static final class Telemetry {
  int speedRaw = -1, battery = -1, temp = -1, tripRaw = -1, rangeRaw = -1;
  long ts;

  /** G3 speed register is 0.1 km/h (25 km/h reads as 250). */
  double speedKmh() { return speedRaw < 0 ? -1 : Math.min(99.9, speedRaw / 10.0); }
  int batteryPercent() { return battery < 0 ? -1 : battery > 100 ? Math.min(100, battery / 10) : battery; }
  /** Auto-scale range: km, 0.1 km, 0.01 km or metres depending on raw magnitude. */
  double rangeKm() { return scaleMeters(rangeRaw, true); }
  double tripKm() { return scaleMeters(tripRaw, false); }

  private static double scaleMeters(int raw, boolean range) {
   if (raw <= 0) return -1;
   double limit = range ? 120 : 100000;
   // < 1000: most G3 registers use 0.1 km (e.g. 784 = 78.4 km).
   if (raw < 1000) {
    double km = raw / 10.0;
    return km <= limit ? km : raw / 100.0;
   }
   // 1000+: try 0.01 km first (e.g. 7840 = 78.4 km), then metres.
   double km = raw / 100.0;
   if (km <= limit) return km;
   km = raw / 1000.0;
   return km <= limit ? km : raw;
  }
 }

 Telemetry telemetry() throws Exception {
  requireReady();
  Telemetry t = new Telemetry();
  t.ts = System.currentTimeMillis();
  try { t.speedRaw = read(0x57); } catch (Exception ignored) {}
  try { t.battery = read(0x55); } catch (Exception ignored) {}
  try { t.temp = read(0x6B); } catch (Exception ignored) {}
  try { t.tripRaw = read(0x68); } catch (Exception ignored) {}
  try { t.rangeRaw = read(0x5F); } catch (Exception ignored) {}
  return t;
 }

 void close() { ready = false; wire.close(); }
}
