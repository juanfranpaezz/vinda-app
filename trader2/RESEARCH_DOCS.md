# Trader 2 — Dónde está la documentación de investigación

El código ejecutable de este MVP vive en esta carpeta (`trader2/`).

Los documentos de planificación e investigación (pilares, meta-epistemología, decisión MVP) están en el repo VINDA bajo:

`.planning/trader2_research/`

**Índice principal**

| Archivo | Rol |
|---------|-----|
| `PLAN_TRADER2_INVESTIGACION_2026-03-23.md` | Plan original 17 pilares |
| `TRADER2_MVP_ARQUITECTURA_DECISION_2026-03-23.md` | Decisión arquitectura MVP |
| `TRADER2_META_EPISTEMOLOGIA_Y_AUTOCRITICA_2026-03-23.md` | Cómo investigar + autocrítica (obligatorio antes de research serio) |
| `TRADER2_*.md` | Un archivo por pilar (investigación ya hecha, SNAPSHOT) |
| `PLAN_INVESTIGACION_SENTIMIENTO_SOCIAL_2026-03-26.md` | Plan profundo “rumor de calle” / sentimiento / poder / cultura (inglés, SNAPSHOT) |

**Continuidad (2026-03-31):** Fase 1 dominios A1 y A2 **COMPLETADOS**. Entregables:
- `.planning/trader2_research/TRADER2_FASE1_A1_CROWD_PSYCHOLOGY_2026-03-31.md` (rCSI spec, regime mapping, academic foundation)
- `trader2/research/sentiment/A1_crowd_psychology.md` (expanded: 7 domains, 30 sources, whale manipulation, social media amplification, market cap differences, liquidation cascade thresholds, memecoin mania detector)
- `trader2/research/sentiment/A2_cognitive_biases.md` (7 cognitive biases as market microstructure: anchoring, disposition effect, confirmation/echo chambers, recency, gambler's/hot hand, overconfidence/leverage, narrative economics; 28 sources; bias cascade interaction model; rCSI A2 overlay spec; SOPR/NUPL on-chain signals; Oct 2025 crash case study)
- `trader2/research/sentiment/A3_generational_psychology.md` (generational cohorts, first-time investor psychology, diamond hands culture, wealth effect amplification, trauma across cycles, geographic patterns, attention span compression; 34 sources; Participant Composition Index; NUPL wealth effect monitor; diamond hands capitulation detector; Kimchi Premium signal; narrative velocity monitor)

A1 incluye: rCSI revisado (5 componentes equities + 4 crypto, todos gratis), 5 regimes detectables, 3 case studies con data, 8 failure modes, signal spec para sizing modulation, herding CSAD detection, cascade thresholds, Musk effect quantified, sentiment rotation by market cap.

A2 incluye: 52-week high anchoring strategy (130 bps/week from Jia et al. 2025), SOPR/NUPL disposition effect detection, leverage cascade risk model (Oct 2025 $19B case), narrative lifecycle model (6 phases), bias interaction cascades (3 composite patterns), cognitive bias overlay for rCSI (bias_adjustment factor -0.30 to +0.25). All data free ($0). 3 new API integrations needed (CryptoQuant, Google Trends, LunarCrush).

A3 incluye: Generational cohort demographics (Gen Z 51% ownership, Boomers 8-10%), Participant Composition Index (PCI) composite of 5 on-chain/search metrics, first-time investor behavior patterns with STH supply tracking, diamond hands capitulation detector (CDD + HODL waves), NUPL-based wealth effect monitor, trauma/loss aversion patterns across 2018/2022/2025 cycles, Kimchi Premium geographic divergence signal, narrative velocity monitor (TikTok-era cycle compression), session liquidity filter. 8 new signals, all data free ($0). Integration architecture with rCSI (A1) and bias overlay (A2) fully specified. 34 sources.

**A4 COMPLETADO (2026-03-31):**
- `trader2/research/sentiment/A4_power_dynamics.md` (8 power domains: whale taxonomy, exchange manipulation, institutional vs retail flows, miner economics, stablecoin flows, regulatory power, market maker behavior, dark pool/OTC dynamics; Power Dynamics Composite Index (PDCI); 18 new signals all free; 40 sources; cross-domain regime detection; full integration architecture with rCSI/A2/A3)

A4 incluye: Whale classification by 6 entity types with on-chain detection heuristics, wash trading scale quantified ($2.57B DEX in 2024), spoofing detection framework (31% of large orders spoofable per Fabre & Challet 2025), Oct 2025 $19B liquidation cascade anatomy, CME-Binance basis spread signal, ETF flow as primary institutional indicator, MPI + Hash Ribbon miner signals, SSR + USDT mint/burn stablecoin signals (degrading post-ETF), regulatory impact taxonomy with 6 event types quantified, market maker withdrawal as crash predictor (4 historical cases), OTC indirect detection via Coinbase Premium. PDCI composite index with 7 weighted components. 18 new signals, 7 new API integrations, all $0.

**Grid Trading Research (2026-04-01, UPDATED):**
- `trader2/research/GRID_TRADING_RESEARCH.md` — Comprehensive grid trading research (supersedes grid_trading_analysis.md). 8 sections: core concept + variants (arithmetic/geometric/DGT), success conditions, 5 failure modes with adversarial assessment, integration architecture with Donchian engine (regime-routed strategy), backtesting methodology (walk-forward with 1h data), implementation estimate (8-13 days), capital analysis for 430K ARS ($358 = paper trading only), crypto vs ETF comparison (crypto strongly preferred). 20 sources (5 academic incl. Chen et al. DGT proof of zero expectation for static grid). Conclusion: YES as secondary crypto-only module; Phase 0 = Binance native bot validation; Phase 1 = custom backtest engine; Phase 2 = integration with Donchian. Decision gates at each phase.
- `trader2/research/grid_trading_analysis.md` — Prior version (2026-03-31), retained for reference.

**A5 COMPLETADO (2026-03-31, REWRITTEN):**
- `trader2/research/sentiment/A5_social_media_dynamics.md` (8 social media domains: platform-specific dynamics (X/Reddit/TikTok/Discord/Telegram/YouTube), viral financial content propagation with reflexivity feedback loop, echo chambers in trading communities, influencer effects quantified (Musk 3% avg, diminishing), FOMO/FUD propagation speed by platform, algorithmic amplification of extreme sentiment, bot detection and inorganic sentiment (15% X bots, 56% Telegram manipulation), cross-platform sentiment cascades with 5-phase model; Social Media Dynamics Composite Index (SMDCI) with 7 components)

A5 incluye: Platform taxonomy with signal quality ranking (Reddit HIGH, X MEDIUM, TikTok LOW, Telegram LOW). WSB echo chamber quantified (-8.5% HPR at peak attention, Lyocsa 2024). Social contagion: users 4-9x more likely to start new discussions after commenting (Semenova & Winkler 2025). Finfluencer crisis: 75%+ lack disclosures (CFA Institute). Kraken survey: 84% FOMO, 81% FUD decisions (n=1,248). LUNA crash: bot sentiment MORE predictive than human sentiment (Yu et al. 2025, 33K tweets). Crowd wisdom signals predict short-term crypto returns OOS (Electronic Markets 2025, 28K signals). SMDCI: 7 components (social volume anomaly 20%, cross-platform consensus 20%, echo chamber intensity 15%, influencer momentum 15%, FOMO/FUD velocity 15%, sentiment quality 10%, extremity ratio 5%). 10 new signals, 2 new API integrations (LunarCrush, Reddit PRAW). 36 sources (25 academic). Full 5-layer integration architecture (rCSI + Bias Overlay + PCI + PDCI + SMDCI) with clamped sizing [0.25, 2.00].

**PHASE 1 CONSOLIDATED (2026-03-31):**
- `trader2/research/sentiment/PHASE1_CONSOLIDATED_SIGNALS.md` -- MASTER REFERENCE for Phase 2 implementation. Contains: complete signal table (59 signals, ~45 unique after dedup), all 15 API sources mapped, 3-layer composite architecture (rCSI 35% + Behavioral 30% + Structural 35%), final sizing multiplier pseudocode, 12-week sprint plan, Minimum Viable Sentiment Module (6 signals), cross-domain correlation warnings, decision log. 167 total sources across A1-A5.

**PHASE 1 COMPLETE.** All 5 domains (A1-A5) researched and documented. Ready for Phase 2 implementation.
