# Chettriz AI Trader

Free, original Android trading app (Kotlin / Jetpack Compose, Material 3).
Package `com.chettriz.aitrader`, app name **Chettriz AI Trader**, minimum Android 7.0
(API 24). No account, OTP, subscription or fee — everything works locally and free.

Inspired by the strategy-automation concept of platforms like Tradetron; all code,
design and copy here are original.

## What it does

- **Strategy builder + backtester** — combine conditions (price vs SMA/EMA/RSI/MACD,
  indicator crosses, indicator-vs-indicator) with AND/OR logic, direction, quantity /
  capital, stop-loss, target and trailing stop. Every strategy is backtested on
  historical candles (next-bar fills, simplified ₹2/side + 0.02% slippage charges)
  with P&L, win-rate, profit factor, drawdown, equity + candle charts and trade list.
- **AI helpers (on-device)** — plain-English strategy wizard ("RSI below 30 buy,
  target 3%…"), market brief, per-strategy coach notes and a chat assistant.
- **Paper trading desk** — deploy strategies on the built-in simulated ₹10,00,000
  account; live ticks, open positions with unrealised P&L, pause/resume/exit, full
  trade history. Three starter templates are pre-loaded.
- **Watchlist + price alerts** — 10-symbol universe (NIFTY, BANKNIFTY, FINNIFTY,
  SENSEX, RELIANCE, TCS, HDFC, INFY, SBIN, BTC-USD/Yahoo "BTCUSD") with sparklines
  and Above/Below alerts. Market data refreshes from Yahoo Finance (delayed) and
  falls back to a clearly-labelled simulated feed when offline.
- **Multi-broker live mode (bring your own keys)** — Zerodha, Upstox, Angel One,
  Fyers, Dhan, Groww and generic webhook profiles. Credentials are stored
  AES-256-GCM encrypted under an Android Keystore key, never echoed, and live orders
  require an explicit master switch. A live deploy sends the first order through your
  broker and then tracks the position locally — always verify fills/exits in your
  broker app. Groww has no public retail API (honest failure, no fake success);
  Dhan/Fyers orders need an instrument/security-id mapping layer (profile reads work).

## Honest limits

- Alerts, signals and strategy ticks evaluate **while the app is running** (no
  background service in this build).
- Yahoo data is delayed; synthetic fallback data is labelled "Simulated" everywhere.
- Backtest/paper charges are simplified — not a broker contract note.
- This is a testing build (debug-signed). Trading involves risk; nothing here is
  financial advice.

## Build

Termux/`adev` environment only — `gradlew` runs inside `adev`:

```bash
cd ChettrizAiTrader
adev './gradlew testDebugUnitTest assembleDebug'
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Layout

- `app/src/main/java/com/chettriz/aitrader/core/` — models, indicators, backtester,
  market data (synthetic + Yahoo), AI engine, paper engine, broker clients, encrypted stores.
- `app/src/main/java/com/chettriz/aitrader/ui/` — Compose theme, ViewModel, charts, screens.
- `app/src/main/res/` — adaptive + legacy app icon (candles / circuit / trend-arrow artwork).
- `tools/make_icon.py` — regenerates the legacy PNG launcher icons.
- `app/src/test/` — JUnit unit tests for the core engine.
