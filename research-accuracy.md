# Chettriz AI Trader — Signal & Backtest Accuracy Research

Date: 29 Dec 2026 · Scope: on-device, free, Kotlin/Android. Audience: the app's
strategy builder, backtester, paper engine and AI brief.

This report is educational/engineering research, not financial advice. All
indicator parameters below are sensible defaults to validate with walk-forward
tests on the app's own data — they are not claimed profitable.

---

## 0. TL;DR — highest-impact changes first

1. **Add a regime gate before any signal:** trade trend rules only when
   `ADX(14) >= 20–25` with `+DI > -DI` for longs, and price is on the right side
   of EMA(200)/VWAP. This is the single biggest whipsaw reducer in the sources.
2. **Replace % stops with ATR stops:** initial stop `1.5 x ATR(14)`, trail with
   Chandelier Exit (22, 3). Fixed % stops are too tight in high vol and too loose
   in low vol.
3. **Model real Indian costs, date-keyed.** Today's flat ₹2/side + 0.02% slip
   understates a ₹1 lakh delivery round trip by ~5.4x (₹44 vs ₹238). STT alone is
   75–85% of F&O cost after the 1 Apr 2026 hike.
4. **Score setups 0–100 (confluence) instead of raw AND/OR crosses**, with veto
   caps. Show the score and its pillars in the AI brief.
5. **Fix backtest realism gaps:** gap-through fills, trail computed from prior
   bars only, mark-to-market drawdown, longer history (5–10y daily, 60d intraday),
   and report time-based Sharpe/Sortino vs a NIFTY buy-and-hold line.
6. **Size by risk, not lots-fixed:** 0.5–1% risk/trade intraday, 0.5–2% swing;
   if 1 F&O lot already risks more than the budget, skip/warn — do not oversize.
   At NIFTY 25,275 with 1.5×ATR(250pts) stop, 1 lot risks ₹24,375, so a ₹10L
   paper account cannot honour a 1% rule in futures.
7. **Scale risk/stops by volatility regime** (India VIX + ATR percentile):
   calm VIX <12 is *bad* for trend systems (evidence below), not safe.

---

## 1. Evidence base (2024–2026 preferred)

- **Quantsapp strategy library (NSE data, Oct 2025–Sep 2026 tests):**
  - MACD + Supertrend(10,3) gated by daily `ADX(14) > 25` on NIFTY futures:
    only 3 trades in a year, all won, exited when ADX fell below 25. Demonstrates
    both the value and the selectivity cost of an ADX gate.
    https://www.quantsapp.com/backtesting/strategies/macd-supertrend-adx-gated-daily
  - Long-only Supertrend(10,3) 5m intraday NIFTY futures: **−₹27,580 before costs,
    −₹67,079 after ₹20/order + slippage**, 156 trades, PF 0.92, max DD ₹99,269.
    VIX buckets: <11.5 → −₹43,591 (46 trades); 11.5–14.5 → −₹51,387 (65);
    >14.5 → +₹61,711 (44). Quiet sessions (range <0.75%) lost ₹58,616.
    https://www.quantsapp.com/backtesting/strategies/supertrend-intraday-session-window
  - Lesson: raw Supertrend alone is not an edge; costs flipped a marginal system
    deeper negative, and it only worked when the market gave it room to run.
- **Zerodha Varsity (Technical Analysis module):** ADX >25 = strong trend,
  <20 = weak/absent, 20–25 = grey area; use +DI/−DI for direction; Supertrend and
  VWAP explained as trend/location tools.
  https://zerodha.com/varsity/chapter/technical-indicators/
- **TradingView Technical Ratings (documented method):** 26 constituents
  (15 MAs incl. SMA/EMA 10/20/30/50/100/200, Hull 9, VWMA 20, Ichimoku; 11
  oscillators incl. RSI 14, Stochastic 14,3,3, ADX 14, MACD 12,26,9). Each scores
  −1/0/+1; group score is the mean; categories: Strong Sell < −0.5, Sell −0.5..−0.1,
  Neutral −0.1..0.1, Buy 0.1..0.5, Strong Buy > 0.5. ADX counts as buy only if
  `+DI > −DI and ADX > 20 and rising` (mirror for sell).
  https://in.tradingview.com/support/solutions/43000614331-technical-ratings/
- **Trendlyne DVM:** 0–100 composite sub-scores (Durability, Valuation, Momentum),
  Momentum explicitly from bullish/bearish technicals incl. volume/sentiment.
  https://help.trendlyne.com/support/solutions/articles/84000347982-what-is-the-trendlyne-dvm-score-and-how-does-it-work-
- **Chartink** is a boolean screener (AND/OR scans), not a scorer — useful model
  for the app's rule builder, but it has no 0–100 weighting to copy.
  https://chartink.com/screener
- **Charges (live pages checked 29 Dec 2026):** Zerodha charges page for brokerage,
  STT, NSE transaction charges, GST, SEBI, stamp, DP, IPFT.
  https://zerodha.com/charges/
  India Budget 2026–27 raised F&O STT effective 1 Apr 2026 (futures 0.02%→0.05%
  sell; options premium 0.10%→0.15% sell); equity delivery/intraday STT unchanged.
- **Lot sizes (NSE circular NSE/FAOP/70616):** from 31 Dec 2025 for new contracts
  (existing quarterly/half-yearly from 31 Mar 2026): NIFTY 75→**65**, BANKNIFTY
  35→**30**, FINNIFTY 65→60, MIDCPNIFTY 140→120, NIFTYNXT50 25. Sensex (BSE) 20.
  https://nsearchives.nseindia.com/content/circulars/FAOP70616.pdf
- **Costs/overfitting literature:** Bailey & López de Prado, *The Probability of
  Backtest Overfitting* and *The Deflated Sharpe Ratio* (SSRN) — deflate reported
  Sharpe by the number of trials and non-normality; PBO via combinatorially
  symmetric cross-validation. **SEBI's FY25 equity-derivatives study:** ~91% of
  individual traders lost money (aggregate net loss ~₹1.06 lakh crore), despite
  2024 curbs — the base rate any retail system must beat.
- **Repainting:** TradingView Pine docs on repainting (bar-close vs intrabar
  values). https://www.tradingview.com/pine-script-docs/concepts/repainting/
- **Rates for Sharpe risk-free:** RBI repo 6.00% after the 2026 hikes; India 10Y
  G-Sec ~7.27% on 29 Dec 2026 (FBIL/RBI NSDP). Use 10Y G-Sec as the app's default
  risk-free (user-editable).

---

## 2. (a) Recommended indicator set — exact, Kotlin-implementable

Keep SMA/EMA/RSI/MACD. Add the following, all O(n) on-device. Compute each series
once per backtest and cache (as `BacktestEngine` already does for rule series).

Notation: `EMA(x,n)` seed = SMA of first n, `k = 2/(n+1)`. Wilder smoothing for
ATR/ADX/RSI: `avg = avg + (x - avg)/n`.

### 2.1 ATR(14) — foundation for stops/sizing/volatility
```
TR[i] = max(high-low, |high-closePrev|, |low-closePrev|)
ATR = WilderSmooth(TR, 14)          // first value = SMA(TR[1..14])
ATR% = 100 * ATR / close
```
Warm-up: 14 bars (+1 for prev close).

### 2.2 Supertrend(10, 3) — locked, non-repainting
```
src = (high+low)/2
basicUpper = src + 3*ATR(10);  basicLower = src - 3*ATR(10)
upper[i] = (basicUpper[i] < upper[i-1] || close[i-1] > upper[i-1]) ? basicUpper[i] : upper[i-1]
lower[i] = (basicLower[i] > lower[i-1] || close[i-1] < lower[i-1]) ? basicLower[i] : lower[i-1]
trendUp[i] = close[i] > upper[i] ? up : close[i] < lower[i] ? down : trendUp[i-1]
direction = +1 (uptrend, line=lower) / -1 (downtrend, line=upper)
```
Rules: signal only on the bar where direction flips; evaluate at close, fill next
bar (already the app's semantics). Settings to expose: period 7/10/14, mult
2.5/3.0/3.5. Defaults: intraday (10,3) on 5m; swing (10,3) or (7,3) on 1d.
Never use a "future-confirmed" variant.

### 2.3 ADX(14)/+DI/−DI (Wilder) — trend-strength gate
```
+DM = high[i]-high[i-1] if >0 and > (low[i-1]-low[i]) else 0   (mirror for -DM)
+DI = 100 * WilderSmooth(+DM,14) / ATR(14)                     (mirror for -DI)
DX  = 100 * |+DI - -DI| / (+DI + -DI)
ADX = WilderSmooth(DX, 14)
```
Gate defaults (from Varsity/TV): longs require `ADX >= 22`, `+DI > -DI`;
full weight at `ADX >= 25`. `ADX < 18` ⇒ trend tools off (chop). Exit trend
positions when ADX < 20 (hysteresis avoids flip-flopping at the threshold).

### 2.4 VWAP — session-anchored (intraday) / 20-day anchored (swing proxy)
```
Intraday (reset each NSE session 09:15):
  cumPV += typicalPrice * volume ; cumV += volume ; VWAP = cumPV/cumV
  typicalPrice = (high+low+close)/3
Swing proxy: rolling 20-bar VWAP on daily bars (same formula, window 20).
```
Also compute `VWAP1SD = VWAP ± sqrt(cumP2V/cumV - VWAP^2)` only if bands wanted.
Longs only above VWAP (and VWAP not falling fast); shorts only below. Reset at
session start — do **not** carry yesterday's VWAP into today.

### 2.5 EMA ribbon (replaces single-MA crosses)
```
EMA9, EMA21, EMA50, EMA200 (daily) ; EMA9, EMA21, EMA50 (intraday)
Trending-up ribbon: close > EMA50 and EMA9 > EMA21 > EMA50
```
Use EMA200 as the higher-timeframe regime filter on swing; on daily charts do not
trade until bar 200 (warm-up). Ribbon slope: `EMA21[i] > EMA21[i-5]`.

### 2.6 RSI(14) + MACD(12,26,9) — momentum, with context
Keep current Wilder RSI/MACD. Add rules:
- Trend longs want RSI in 50–70 and rising; RSI <50 = momentum against longs.
- MACD histogram rising for 2 bars + line above signal; line above zero for
  full weight. Avoid entering on MACD cross when price is extended (>2.5 ATR
  from EMA21).

### 2.7 Bollinger(20, 2) + squeeze
```
mid = SMA(close,20); sd = stdev(close,20) (population)
upper = mid + 2*sd ; lower = mid - 2*sd
%B = (close-lower)/(upper-lower)
Bandwidth = (upper-lower)/mid
Squeeze[i] = Bandwidth[i] <= min(Bandwidth[i-25..i-1])   // ~6-month low on daily; 100-bar low intraday
```
Use squeeze as a *state*, not a signal: after a squeeze, require a close outside
the band **plus** volume/ADX confirmation before trading the expansion.
%B >1 (above upper) = chasing for longs; score it down.

### 2.8 Stochastic(14,3,3) — timing only inside a trend
```
%Kraw = 100*(close - minLow14)/(maxHigh14 - minLow14)
%K = SMA(%Kraw,3); %D = SMA(%K,3)
```
Only as a pullback-timing trigger when higher-timeframe trend is up
(%K crosses %D upward below 50–80). Never as a standalone reversal bet in a downtrend.

### 2.9 Chandelier Exit (22, 3) — trailing stop & swing exit
```
Long stop  = maxHigh(22) - 3*ATR(22)
Short stop = minLow(22)  + 3*ATR(22)
```
Ratchet only favourably. For intraday use lookback 14–22 bars of the traded
timeframe; for daily, classic 22 (≈ one trading month).

### 2.10 Volume confirmation
```
RVOL = volume / SMA(volume, 20)        // intraday: same-time-of-day median if available; else 20-bar SMA
OBV[i] = OBV[i-1] + sign(close-closePrev)*volume
```
Breakouts without RVOL ≥ ~1.2 get half/no confluence credit (see §3).

### 2.11 Presets

| Use | Trigger (all at bar close) | Gates | Stop / trail | Target handling |
|---|---|---|---|---|
| Intraday trend 5m/15m | Supertrend flip **or** EMA9/21 cross aligned with VWAP | ADX≥22, +DI>−DI, price>VWAP, EMA200/50 regime | Initial 1.5×ATR(14); trail Chandelier(22,3) or Supertrend; square-off 15:15 | Optional 2R partial / trail exits rest |
| Intraday pullback 15m | %K cross up below 80 after pullback to EMA21 | Daily/15m uptrend (close>EMA50), price>VWAP | Below swing low −0.25×ATR, min 1×ATR | 1.5–2R |
| Swing 1d | EMA21/50 cross or Supertrend flip | Close>EMA200, ADX≥25 for full size, MACD>signal | 2×ATR(14) or Chandelier(22,3) | Trail; review weekly |
| Squeeze breakout 1d | Close outside BB after squeeze | RVOL≥1.2, ADX rising | 1.5×ATR | Trail |

**Which combos cut whipsaws (synthesis):** (i) ADX gate + DI direction,
(ii) Supertrend direction **agreeing** with price-vs-VWAP/EMA200 side,
(iii) ribbon order (9>21>50) instead of a single cross, (iv) no entries in the
first 15 min and none after 15:00 intraday, (v) requiring the *next* bar to hold
the level for swing flips. Each removes a class of chop trades; none removes
lag — expect late entries after gaps.

---

## 3. (b) Confluence scoring 0–100

Philosophy (borrowed from TradingView's documented −1/0/+1 averaging and
Trendlyne's 0–100 composites): score pillars, cap on vetoes, and **calibrate**
by bucketing backtest trades by score — if the 80+ bucket does not beat the
60–69 bucket out-of-sample, the weights are wrong.

### Long score (shorts mirror signs)

**A. Trend structure — 30**
- Close > EMA200 (daily regime) … 5
- EMA9 > EMA21 > EMA50 (ribbon ordered) … 5
- Supertrend uptrend … 6
- ADX(14) ≥25 and +DI > −DI … 7 (ADX 20–24 with +DI>−DI ⇒ 4)
- EMA21 slope > 0 over 5 bars … 4
- Higher highs & higher lows over last 10 bars … 3

**B. Momentum — 20**
- RSI(14) in 50–70 … 5 · RSI rising vs 3 bars ago … 2
- MACD line > signal … 5 · histogram rising … 3
- Stochastic %K > %D and %K < 80 … 3
- ROC(10) > 0 … 2

**C. Volume / VWAP location — 20**
- Price above session (or 20d) VWAP … 7
- VWAP rising (VWAP[i] > VWAP[i-3]) … 3
- RVOL ≥ 1.2 … 6 (0.8–1.2 ⇒ 3)
- OBV above its EMA20 … 2 · Volume > SMA(volume,20) … 2

**D. Volatility — 15**
- ATR% within 0.5×–2× its 50-bar median … 4
- BB %B in 0.5–1.0 … 4
- Bandwidth above its 20-bar minimum (squeeze releasing) … 4
- ATR percentile (§6) < 90 … 3

**E. Location / risk-reward — 15**
- Not extended: |close−EMA21| ≤ 2.5×ATR … 5
- Reward:risk to next resistance/TP proxy ≥ 1.5 using ATR stop … 5
- No gap > 0.5×ATR already chased at signal … 3
- No earnings/major event in next 2 sessions (swing) … 2

### Vetoes / caps (apply after summing)
- ADX < 18 ⇒ cap 45 (no trend trade). Price below VWAP (long) ⇒ cap 50.
  Close below EMA200 with EMA50<EMA200 ⇒ cap 55 (counter-trend only).
- India VIX > 30 or ATR percentile > 95 ⇒ "NO TRADE" unless score ≥ 85, then
  half risk. Earnings tomorrow (swing) ⇒ no trade.

### Bands → action
- **80–100 (A+):** full risk budget. **70–79 (B):** 0.75× risk. **60–69 (C):**
  0.5× risk or paper-only. **<60:** no trade. Display pillars in the AI brief
  (e.g. "Trend 24/30 · Momentum 15/20 · Volume 16/20 …") so advice is auditable.

Calibration rule: run the backtest storing score per trade; report win rate,
expectancy (₹ and R) and PF **per band**. Monotonicity across bands
out-of-sample is the acceptance test.

---

## 4. (c) Backtest honesty — checklist + current Indian costs

### 4.1 What the current engine already gets right (keep)
From `Backtest.kt`: signals evaluated at bar close and filled at **next bar open**
(no same-bar look-ahead); SL wins ties when both SL/TP touched in a bar;
LONG_SHORT opposite-signal exits; end-of-data force-close; >30-candle minimum.

### 4.2 Gaps to fix (ranked)
1. **Costs are fantasy.** Flat ₹2/side + 0.02% slip/flat handling. Replace with the
   date-keyed stack in §4.3 and show *gross vs after-cost* P&L and cost drag ₹.
2. **Gap-through fills missing.** If a long's bar opens below its stop, fill at
   `min(openAdjusted, stop)` (shorts: `max(...)`), not at the stop. Same logic for
   TP gaps (fill at open if gapped through, still adverse slip).
3. **Trailing uses the current bar's extreme first.** The trail block updates
   `posBest` from the current bar high/low *before* testing SL — this assumes
   intra-bar ordering (high before low) that may not have happened. Use the prior
   bar's extreme to set this bar's trail, or test both orderings pessimistically.
4. **Drawdown on closed trades only.** `equityCurve` steps only on closes, so
   intra-trade drawdown and open-position risk are invisible. Mark equity to
   market every bar (at close) for DD/Sharpe; keep a closed-trade curve too.
5. **History too short.** Data windows (Yahoo): 5m/15m ≈ 5–60d, 1d ≈ 6mo. That
   cannot support EMA200, 30+ trades, or regime diversity. Daily: request 5–10y.
   Intraday: 60d max via Yahoo — label results "insufficient sample" when trades
   <30 (prefer ≥100) and never annualise <1y of data.
6. **No benchmark, no regime split.** Add NIFTY buy-and-hold over the identical
   window (same capital path) and split results by VIX/ADX regime.
7. **No intraday session rules in backtests.** Block entries 09:15–09:30 and after
   15:00, force square-off 15:15 for intraday presets; respect no-volume/circuit bars.
8. **Warm-up trading.** EMA200/ADX signals are null early; ensure no trades until
   the longest lookback is valid (plus a buffer), and disclose the burned-in bars.

### 4.3 Current statutory/brokerage stack (verify at runtime; code as data)

Brokerage model (discount, Zerodha-like): delivery ₹0; intraday/futures
`min(0.03% × value, ₹20)` per executed order; options ₹20/order. Make broker
profile selectable (also flat/percentage profiles) — never hard-code read secrets.

| Charge | Equity delivery | Equity intraday | Futures (sell) | Options (sell, premium) |
|---|---|---|---|---|
| STT (from 1 Apr 2026) | 0.1% buy + 0.1% sell | 0.025% sell | **0.05% sell** | **0.15% sell** (exercised: 0.15% intrinsic) |
| NSE txn charges | 0.00307% | 0.00307% | 0.00183% | 0.03553% (on premium) |
| SEBI | ₹10/crore | ₹10/crore | ₹10/crore | ₹10/crore |
| Stamp (buy) | 0.015% | 0.003% | 0.002% | 0.003% |
| GST | 18% × (brokerage + SEBI + txn) | same | same | same |
| DP (sell, per scrip) | ₹15.34 | — | — | — |
| IPFT (NSE) | ₹0.01/crore + GST | same | same | same |

Historic F&O STT for old backtests: ≤30 Sep 2024 futures 0.0125%, options 0.0625%
sell (0.125% exercised); 1 Oct 2024–31 Mar 2026 futures 0.02%, options 0.10% sell
(0.15% exercised). Key the table by trade date.

**Worked round trips (computed 29 Dec 2026, buy=sell price, NSE, discount broker):**
- Equity intraday ₹1,00,000: brokerage ₹40, STT ₹25.00, txn ₹6.14, SEBI ₹0.20,
  stamp ₹3.00, GST ₹8.34 → **₹82.68 = 0.083% of position**. App's current model: ₹44.
- Equity delivery ₹1,00,000: STT ₹200, stamp ₹15, DP ₹15.34, txn ₹6.14, GST ₹1.14,
  SEBI ₹0.20 → **₹237.82 = 0.238%**. Current model ₹44 (5.4× low).
- NIFTY futures 1 lot (65 × 25,275, notional ₹16.43L): STT ₹821.44 (84% of cost),
  brokerage ₹40, txn ₹60.13, stamp ₹32.86, GST ₹18.61, SEBI ₹3.29 →
  **₹976.32 = 0.059% of notional**. Current model ₹661 (slip-heavy, charges-light).
- BANKNIFTY futures 1 lot (30 × 63,000): **₹1,116.09 (0.059%)**.
- Options on ₹1,00,000 premium turnover: **₹284.29 (0.284% of premium)** — why
  premium-buying needs much bigger moves after 1 Apr 2026.

Slippage add-ons (separate from statutory): NIFTY futures 1–2 ticks
(0.05–0.10 pts/side ≈ ₹3–7/lot/side — small vs ₹976); large-cap equity intraday
0.05–0.10%/side; delivery 0.1–0.25%/side; small/midcap 0.25–0.5%/side. Cap order
size to ≤5–10% of that bar's volume; skip zero-volume bars. Current app slip
0.02%/side ≈ 5 pts on NIFTY — reasonable for index futures, optimistic for stocks.

Taxes note: backtests are pre-income-tax. Intraday/F&O are business income (slab);
delivery equity: STCG 20%, LTCG 12.5% above ₹1.25L exemption (STT-paid) per
Budget 2024 — re-verify each FY before showing post-tax numbers.

### 4.4 Honesty checklist (ship each backtest with it)
- [ ] Point-in-time adjusted data; splits/bonus handled; session/holiday calendar.
- [ ] Indicators use bar `t` only; no repainting/pivot look-ahead; warm-up burned.
- [ ] Next-open fills; gap-through stops; SL-first ties; prior-bar trails.
- [ ] Full date-keyed costs + slippage; gross vs net shown; cost drag ₹ shown.
- [ ] ≥30 trades (target ≥100), ≥1 full year for swing; monthly returns shown.
- [ ] Walk-forward: tune on earlier years, test on later unseen years; count trials.
- [ ] Parameter neighbourhood (±20%) stable; score bands monotonic out-of-sample.
- [ ] Benchmark curve (NIFTY B&H, same window/capital) + regime splits (VIX/ADX).
- [ ] MTM drawdown + duration; longest losing streak; top-5-trade concentration %.
- [ ] "Insufficient sample — do not trust annualised metrics" badge when short.

---

## 5. (d) Metrics — formulas for the results screen

Compute on **daily mark-to-market equity** `E_t` (flat days included), `r_t = E_t/E_{t-1} − 1`.
Risk-free default: 10Y G-Sec (~7.27% late Dec 2026), `rf_d = (1+rf)^(1/252) − 1`.
Require ≥60 daily observations else show "n/a (short sample)". (Today's
`sharpeApprox` = per-trade mean/std × √trades — rename to *per-trade Sharpe*;
do not present it as annualised.)

- **Sharpe (ann.)** = `mean(r − rf_d) / stdev(r) × √252` (sample stdev).
- **Sortino (ann.)** = `mean(r − rf_d) / DD × √252`,
  `DD = sqrt( mean( min(r − rf_d, 0)^2 ) )` over all days.
- **Max drawdown** = `max_t (peak_t − E_t)/peak_t`; also report duration (days
  peak→trough→recovery) and ₹ drawdown.
- **Calmar** = CAGR / |MaxDD| (label window; classic uses 36 months).
  CAGR = `(E_end/E_start)^(252/n) − 1`.
- **Profit factor** = Σ(positive trade P&L net of costs) / |Σ(negative)|.
- **Win rate** = wins / total (exclude exact breakevens); **payoff** = avgWin/|avgLoss|.
- **Expectancy** = `p·avgWin − (1−p)·|avgLoss|` (₹); in R:
  `R_i = side·(exit−entry)/(entry−initialStop)`, expectancy_R = mean(R_i).
- **Recovery factor** = net profit / |MaxDD ₹|.
- **SQN (Van Tharp)** = `√N · mean(R)/stdev(R)` — <1.6 poor, 1.6–2.5 average,
  2.5–3 good, >3 excellent (needs ≥30–100 trades).
- **vs benchmark (NIFTY 50 TRI or price index, same window):**
  β = Cov(r_s, r_m)/Var(r_m); α_ann ≈ 252·[mean(r_s) − rf_d − β(mean(r_m) − rf_d)];
  Information ratio = mean(r_s−r_m)/stdev(r_s−r_m) × √252;
  up/down capture ratios. Always plot both curves; a strategy that only wins in
  bull years must say so.

Deflation: if the user sweeps many parameters, report trials tried and prefer
Deflated Sharpe / walk-forward over the single best in-sample number.

---

## 6. (e) Position sizing + volatility regimes

### Sizing rules (implement in paper engine + backtest quantity suggestion)
1. **Fixed-fractional risk (default):**
   `riskAmount = equity × riskPct`; `units = floor(riskAmount / |entry − stop|`;
   for F&O `lots = floor(units / lotSize)`; if lots < 1 ⇒ **skip** (flag "1 lot
   risks ₹X = Y% — exceeds budget"), never round up silently.
   Defaults: intraday 0.5% (max 1%), swing 0.5–1% (max 2%). Per-name notional cap
   20% of equity; concurrent open risk (heat) ≤ 3% normal, ≤6% hard cap;
   3–5 max positions; daily-loss stop 2%, weekly 6% ⇒ pause.
2. **ATR stop first, then size:** stop distance `= max(1.5×ATR(14), swingExtreme
   ∓ 0.25×ATR)` intraday (swing: 2×ATR or Chandelier). % stops only as a user
   override, converted to ₹ distance.
3. **Kelly — capped and shrunk:** binary `f* = p − (1−p)/b` (b = avgWin/|avgLoss|),
   continuous `f* = μ/σ²`. Use **0.25×–0.5× Kelly**, only with ≥100 trades and
   stable p/b, and cap the result at the fixed-fractional budget above. Full Kelly
   maximises growth only with perfect estimates; with estimation error it
   overbets (growth falls to zero near 2× Kelly) — treat Kelly as a ceiling.
4. **Drawdown throttle:** equity DD >10% ⇒ halve riskPct; >15–20% ⇒ pause and
   require re-validation (walk-forward) before resuming.
5. **India lot reality check (29 Dec 2026):** NIFTY lot 65. Example: ATR 250 pts,
   stop 1.5×ATR = 375 pts ⇒ risk/lot = 375×65 = ₹24,375 ⇒ needs ₹24.4L capital
   for a true 1% rule. BANKNIFTY lot 30 behaves similarly (≈₹25k/lot at matched
   vols). On a ₹10L paper account, index futures will usually violate 1% risk —
   surface this honestly and offer cash-equity/ETF proxies or tighter-stop
   intraday variants rather than pretending 1 lot is "1%".

### Volatility regimes
India VIX = implied 30-day NIFTY vol. Sources band it differently; merged
practical bands (validate on the app's history):
| VIX | Regime | Trend risk × | Stops | Notes |
|---|---|---|---|---|
| <12 | Calm/compressed | 0.5–0.75× | normal ATR | Worst for trend systems (Quantsapp: VIX<11.5 Supertrend −₹43.6k); favour breakouts only with volume, or mean-reversion presets |
| 12–17 | Normal | 1.0× | normal | Default |
| 17–25 | Elevated | 0.75× | ×1.25 width | Expect gaps; prefer intraday square-off |
| 25–30 | Stress | 0.25–0.5× | ×1.5 width | A+ scores only; no overnight swing |
| >30 | Crisis | 0 (no new) | — | Stand aside/hedge; existing positions trail tight |

ATR percentile: `pct = rank(ATR%(14) within trailing 252 bars)`.
- <20th: compression/squeeze — breakout watch; do not fade first expansion bar.
- 20–80th: normal sizing. 80–95th: half risk, stop 2–2.5×ATR. >95th: stand aside.
Realised vol check: `RV20 = stdev(log returns,20)×√252×100`; if RV20 diverges
sharply from VIX, trust the larger for stop width.

Adaptation rule: `effectiveRisk% = baseRisk% × regimeMultiplier(VIX) ×
atrMultiplier(pctile)`, and scale stop width by the same vol factor so ₹ risk
stays constant — wider stops mean fewer units, not more ₹ risk.

---

## 7. Implementation notes (Kotlin core)

- Add series kinds: `ATR14, ADX14(+DI/-DI), VWAP(session), BB_MID/UP/LOW/BW/PERCENTB,
  STOCH_K/D, SUPERTREND_DIR, RVOL, OBV, CHANDELIER` to `Indicators.series()` with
  the cache already present; each returns `List<Double?>` aligned to candles.
- `BacktestResult` additions: `dailyEquity`, `sharpeAnn, sortino, calmar,
  maxDdPctMTM, maxDdDays, profitFactor, expectancyR, recoveryFactor, sqn,
  grossPnl, costDrag, benchmarkCurve, alphaAnn, beta, infoRatio`, plus per-score-band
  and per-regime breakdowns. Keep old fields for UI compatibility.
- `CostModel` (date-keyed): `fun charges(kind, side, price, qty, date): Double`
  implementing §4.3 (brokerage profile selectable); unit-test against the five
  worked examples in §4.3.
- Paper engine: reuse the same gate/score/stop/sizing so paper ≈ backtest;
  enforce session square-off and minimum-lot risk warning.
- AI brief: render the 5 pillar scores + regime (VIX/ATR pctile) + cost drag;
  never state a win probability from the score without calibration data.

---

## 8. Sources

1. Zerodha charges (live, 29 Dec 2026): https://zerodha.com/charges/
2. NSE lot-size circular FAOP70616: https://nsearchives.nseindia.com/content/circulars/FAOP70616.pdf
3. Quantsapp — MACD+Supertrend ADX-gated NIFTY: https://www.quantsapp.com/backtesting/strategies/macd-supertrend-adx-gated-daily
4. Quantsapp — Supertrend intraday NIFTY (costs/VIX splits): https://www.quantsapp.com/backtesting/strategies/supertrend-intraday-session-window
5. Zerodha Varsity, Technical Analysis: https://zerodha.com/varsity/chapter/technical-indicators/
6. TradingView Technical Ratings method: https://in.tradingview.com/support/solutions/43000614331-technical-ratings/
7. Trendlyne DVM score: https://help.trendlyne.com/support/solutions/articles/84000347982-what-is-the-trendlyne-dvm-score-and-how-does-it-work-
8. TradingView Pine repainting docs: https://www.tradingview.com/pine-script-docs/concepts/repainting/
9. Bailey & López de Prado — Probability of Backtest Overfitting; Deflated Sharpe Ratio (SSRN).
10. SEBI — Comparative study of growth in the Equity Derivatives Segment (FY25: ~91% of individual traders lost).
11. RBI/FBIL NSDP (repo 6.00%; 10Y G-Sec ~7.27%, 29 Dec 2026) via RBI: https://m.rbi.org.in

*Research-limit note:* the built-in web-search tool returned HTTP 402 (paid plan
required); sources above were verified via direct fetch and the in-app browser
instead. Exact SEBI/SSRN PDF URLs and per-publisher VIX band pages were confirmed
by title/snippet but not deep-fetched; rate/lot figures are from primary pages
(Zerodha charges, NSE circular) checked on 29 Dec 2026.
