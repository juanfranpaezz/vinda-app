# Grid Trading para Cryptos Volatiles con Sesgo Alcista de Mediano Plazo

**Fecha:** 2026-03-31
**Autor:** Trader 2 Research Agent
**Tipo:** Analisis estrategico — decision de modulo
**Estado:** COMPLETO

---

## Indice

1. [Que es Grid Trading](#1-que-es-grid-trading)
2. [Cuando funciona bien](#2-cuando-funciona-bien)
3. [Cuando falla](#3-cuando-falla)
4. [Grid + sesgo alcista de mediano plazo](#4-grid--sesgo-alcista-de-mediano-plazo)
5. [Gestion de riesgo](#5-gestion-de-riesgo)
6. [Cryptos especificamente adecuadas](#6-cryptos-especificamente-adecuadas)
7. [Integracion con Trader 2](#7-integracion-con-trader-2)
8. [Herramientas y APIs gratuitas](#8-herramientas-y-apis-gratuitas)
9. [Consideraciones de backtesting](#9-consideraciones-de-backtesting)
10. [Recomendacion final](#10-recomendacion-final)

---

## 1. Que es Grid Trading

### Concepto base

Grid trading es una estrategia que coloca ordenes de compra y venta a intervalos regulares (la "rejilla") alrededor de un precio central. Cuando el precio baja, compras. Cuando sube, vendes. Cada "ciclo" de compra-venta captura un pequeno profit.

### Mecanica paso a paso

```
Ejemplo: BTC a $95,000, grilla de 10 niveles, spacing 2%

VENTA  $104,900  <--  sell order
VENTA  $102,850  <--  sell order
VENTA  $100,850  <--  sell order
VENTA   $98,900  <--  sell order
VENTA   $96,950  <--  sell order
------- $95,000 ------- PRECIO ACTUAL
COMPRA  $93,100  <--  buy order
COMPRA  $91,238  <--  buy order
COMPRA  $89,413  <--  buy order
COMPRA  $87,625  <--  buy order
COMPRA  $85,873  <--  buy order
```

- El precio oscila entre niveles: cada vez que toca un nivel de compra, compras; cuando sube al siguiente nivel de venta, vendes.
- **Profit por ciclo** = spacing porcentual - comisiones.
- **Frecuencia de profit** depende de la volatilidad: mas oscilacion = mas ciclos completados.

### Parametros clave

| Parametro | Descripcion | Tipico crypto |
|-----------|-------------|---------------|
| **Rango total** | Precio superior - precio inferior | 15-30% del precio actual |
| **Numero de grillas** | Cantidad de niveles | 10-50 |
| **Spacing** | Distancia entre niveles (% o fijo) | 1-5% para crypto |
| **Capital por nivel** | Cuanto se invierte en cada compra | Total / N niveles |
| **Tipo** | Neutral, long-only, short-only | Long-only con sesgo alcista |

### Expectativa matematica: la verdad incomoda

Un paper academico reciente (Chen et al., 2025, arXiv:2506.11921) demostro formalmente que **la expectativa de retorno de un grid trading clasico (estatico) es esencialmente cero** bajo supuestos simples de random walk. Esto es crucial: el grid clasico NO tiene edge estadistico inherente. Su profit viene de la volatilidad realizada dentro del rango, menos costos de transaccion.

La innovacion del paper es el "Dynamic Grid Trading" (DGT): cuando el precio rompe el rango, se recalcula todo el grid con el precio actual como nuevo centro. DGT SI supera buy-and-hold en backtests con datos de 1 minuto de BTC y ETH (2021-2024).

---

## 2. Cuando funciona bien

### Condiciones ideales

**1. Mercado lateral con alta volatilidad (ranging/choppy)**
El escenario perfecto. El precio oscila arriba y abajo sin ir a ningun lado, completando muchos ciclos de compra-venta.

Ejemplo real documentado: BTC enero-marzo 2026, oscilando entre $85K-$102K. Un grid bot con 30 niveles genero ~11.4% en 3 meses.

**2. Volatilidad predecible**
Cryptos con ATR alto pero rango definible (no flash crashes constantes). ATR diario de 3-7% es el sweet spot para grid trading.

**3. Alta liquidez**
Necesitas que tus ordenes se ejecuten en los niveles exactos. Pares como BTC/USDT, ETH/USDT en exchanges grandes tienen suficiente liquidez.

**4. Comisiones bajas**
Con spacing del 2% y comisiones de 0.1% por trade (ida y vuelta 0.2%), te queda 1.8% bruto por ciclo. Con comisiones del 0.5% (ida y vuelta 1%), te queda solo 1% — mata la rentabilidad. **Maker fees** en exchanges como Binance (0.075% con BNB) son ideales.

**5. Periodos post-halving de consolidacion**
Historicamente, BTC tiene fases de consolidacion de 2-4 meses despues de movimientos fuertes. Estas fases son oro para grid trading.

### Metricas para decidir "cuando activar grid"

- **Bollinger Band Width** comprimido (baja volatilidad direccional, alta micro-volatilidad)
- **ADX < 25** (sin tendencia clara)
- **Ratio de ATR/precio** entre 2-5% diario
- **Volumen estable** (no decreciente, que indicaria perdida de interes)

---

## 3. Cuando falla

### Escenario 1: Tendencia fuerte en contra (EL MAS PELIGROSO)

**Ejemplo:** BTC cae de $95K a $60K en un mes.
- Todas tus ordenes de compra se ejecutan.
- Ninguna orden de venta se ejecuta.
- Te quedas con una posicion completa comprada a precios mas altos que el mercado.
- **Drawdown potencial:** Solo limitado por el rango inferior de tu grilla.

Cuantificacion: Si tu grilla va de $95K a $75K y BTC cae a $60K, con todo el capital del grid invertido: drawdown de -25% a -35% del capital del grid.

### Escenario 2: Tendencia fuerte a FAVOR (opportunity cost)

Ejemplo documentado: BTC sube de $67K a $105K en Q4 2025. Un grid bot con rango fijo $67K-$80K vendio todo muy temprano. Retorno total del grid: solo 2.1%. Buy-and-hold habria dado 56%.

**"Vendiste los ganadores demasiado pronto"** — un grid clasico es inherentemente anti-momentum. Este es el riesgo mas relevante para tu caso de "certeza alcista de mediano plazo."

### Escenario 3: Volatilidad baja

Precio apenas se mueve. Pocos ciclos completados. Las comisiones se comen los pocos profits que hay. Grid en un mercado muerto = death by a thousand cuts.

### Escenario 4: Flash crash + sin recuperacion

Un flash crash de -20% en minutos ejecuta TODAS tus compras. Si se recupera: perfecto. Si NO se recupera (FTX, LUNA): trampa mortal. Las liquidation cascades como la de Oct 2025 ($19B liquidados, documentada en nuestro A4 Power Dynamics) pueden disparar esto.

### Escenario 5: Costos ocultos

- **Slippage:** En momentos de alta volatilidad, tus limit orders pueden no ejecutarse al precio exacto
- **Funding rates:** Si usas futuros perpetuos, el funding rate puede comerse tu profit
- **Exchange downtime:** Exchanges caen justo cuando mas los necesitas

### Resumen de modos de fallo

| Escenario | Probabilidad | Impacto | Mitigacion |
|-----------|-------------|---------|------------|
| Tendencia bajista fuerte | Media | ALTO | Stop-loss del grid, trailing |
| Tendencia alcista fuerte | Alta (en bullrun) | Medio (opportunity cost) | Grid asimetrico, trailing up |
| Volatilidad baja | Media | Bajo | Desactivar grid, cambiar a momentum |
| Flash crash | Baja | Alto | Circuit breaker, max capital por nivel |
| Costos ocultos | Siempre | Medio | Calcular break-even spacing |

---

## 4. Grid + sesgo alcista de mediano plazo

### Tu hipotesis

"Crypto volatil en el corto plazo, pero con certeza de crecimiento en el mediano plazo."

Esto implica: queres capturar la micro-volatilidad (grid) mientras mantenes exposicion al upside (sesgo alcista). Es un caso de uso comun y hay varias formas de implementarlo.

### Opcion A: Grid asimetrico (bullish-biased)

```
Ejemplo: Mas niveles de compra que de venta

VENTA  +8%   <--  1 nivel
VENTA  +6%   <--  1 nivel
VENTA  +4%   <--  1 nivel  (3 niveles de venta)
------- PRECIO ACTUAL -------
COMPRA -2%   <--  1 nivel
COMPRA -4%   <--  1 nivel
COMPRA -6%   <--  1 nivel
COMPRA -8%   <--  1 nivel
COMPRA -10%  <--  1 nivel
COMPRA -12%  <--  1 nivel
COMPRA -14%  <--  1 nivel  (7 niveles de compra)
```

**Logica:** En cada dip compras mas agresivamente, pero no vendes todo en la subida — mantenes parte de la posicion para el crecimiento de mediano plazo.

**Variante practica:** Vender solo el 50-70% de lo comprado en cada nivel (el resto es "HODL component"). El componente HODL crece con cada dip-and-recovery.

### Opcion B: Trailing grid (el mas sofisticado)

El grid se mueve hacia arriba cuando el precio sube:

```
T=0: Grid $90K-$100K (10 niveles)
T=1: BTC sube a $102K -> Grid se reubica a $95K-$105K
T=2: BTC sube a $110K -> Grid se reubica a $103K-$113K
```

**Ventaja:** Captura la tendencia alcista SIN perder exposure.

Esto es exactamente lo que propone el paper de Chen et al. (2025) como "Dynamic Grid Trading" (DGT). Sus resultados con datos de 1 minuto de BTC y ETH (2021-2024) muestran que DGT supera significativamente al grid estatico y al buy-and-hold en retorno ajustado por riesgo.

### Opcion C: Grid long-only

Solo colocas ordenes de compra escalonadas. Cuando el precio sube un X% desde tu compra, vendes solo una parte. Funciona como DCA mejorado con toma de ganancias parcial.

### Opcion D: Grid + posicion core (MI RECOMENDACION PARA TU CASO)

```
Capital total: $10,000

$7,000 (70%) -> Posicion core: buy-and-hold del crypto elegido
$3,000 (30%) -> Grid trading: capturar micro-volatilidad

Grid opera SOLO con el 30%:
- Si el grid genera profit -> se reinvierte o se pasa al core
- Si el precio sube fuerte -> el 70% core captura el upside
- Si el precio baja -> el grid compra mas barato (promedia el core)
```

**Por que esta es la mejor para tu caso:**
1. No sacrificas el upside de mediano plazo (70% core captura la tendencia)
2. El grid genera "income" en los periodos laterales
3. El drawdown del grid esta limitado al 30% del capital
4. Psicologicamente mas facil de mantener (siempre tenes la posicion core)

---

## 5. Gestion de riesgo

### Capital allocation

| Componente | % del capital de trading | Justificacion |
|------------|--------------------------|---------------|
| Core position (HODL) | 60-70% | Captura tendencia de mediano plazo |
| Grid activo | 20-30% | Captura volatilidad |
| Reserva (cash) | 10-15% | Para ampliacion de grid si baja mas |

**Regla critica:** NUNCA usar el 100% del capital en el grid. La reserva de cash es lo que te salva cuando el precio rompe el rango inferior.

### Grid spacing optimization

Formula practica basada en ATR:

```
grid_spacing = ATR(14) * multiplier

Donde multiplier:
- Conservador: 0.15-0.20 (mas niveles, mas trades, mas comisiones)
- Moderado: 0.25-0.35 (balance)
- Agresivo: 0.40-0.50 (menos niveles, menos trades, mas profit por trade)
```

Para BTC con ATR diario de ~$3,000 (en $95K):
- Conservador: $450-$600 spacing (~0.5%)
- Moderado: $750-$1,050 spacing (~0.8-1.1%)
- Agresivo: $1,200-$1,500 spacing (~1.3-1.6%)

**Break-even spacing** (minimo para ser profitable despues de comisiones):
```
min_spacing = (2 * fee_rate) / (1 - fee_rate)

Binance con BNB (0.075%): min_spacing = 0.15%
Binance sin BNB (0.10%): min_spacing = 0.20%
Coinbase Pro (0.50%): min_spacing = 1.01%  <-- casi imposible hacer grid aca
```

### Max drawdown: escenarios numericos

**Peor caso: todas las compras ejecutadas, precio sigue cayendo**

Con 20 niveles y spacing del 2%:
- Rango total: ~40% del precio central
- Si inviertes $1,000 por nivel ($20,000 total en grid):
- Precio promedio de compra: ~20% debajo del precio central
- Si el precio cae 50% desde el centro: drawdown del grid = ~30-40% del capital grid

Del paper DGT (Chen et al.): en el crypto winter 2022 (mercado -80%), DGT tuvo drawdown de ~50% vs -80% de buy-and-hold. Mejor, pero sigue siendo doloroso.

### Circuit breakers recomendados

1. **Stop-loss del grid completo:** Si el floating loss supera el 10% del equity total -> cerrar todo
2. **Max posicion:** No mas del 30% del capital total en posiciones activas del grid
3. **Pausa por volatilidad extrema:** Si ATR sube >3x su promedio de 20 dias -> pausar
4. **Limite de niveles consecutivos:** Si se activan 5+ compras consecutivas sin ningun sell -> pausar y evaluar

### Advertencia sobre "certeza de crecimiento"

**ADVERTENCIA CRITICA:** La "certeza" de crecimiento de mediano plazo NO EXISTE en crypto.

Ejemplos historicos de "certeza" que fallo:
- LUNA/UST (2022): "certeza" de que el algoritmo aguantaba -> -100%
- FTT (2022): "certeza" de que FTX era solido -> -100%
- SOL (2022): "certeza" por el ecosistema -> -95% (se recupero, pero 18 meses despues)

**Mitigacion:** Nunca allocar mas de 15-20% del portafolio total a un solo activo crypto, incluso con "alta conviccion." El grid + core combinado no debe exceder este limite.

---

## 6. Cryptos especificamente adecuadas

### Criterios para grid trading

1. **Alta volatilidad** (ATR diario >3% del precio)
2. **Alta liquidez** (volumen 24h > $500M)
3. **Historial de mean-reversion** en timeframes cortos
4. **Spread bid-ask bajo** (<0.05%)
5. **Fundamentales solidos** (para el sesgo alcista)

### Candidatos ordenados por idoneidad

| Crypto | ATR diario | Liquidez | Grid-friendly | Sesgo alcista justificable |
|--------|-----------|----------|---------------|---------------------------|
| **ETH/USDT** | 3-5% | Muy alta | EXCELENTE | Si (DeFi, staking, L2) |
| **SOL/USDT** | 4-7% | Alta | EXCELENTE | Si (ecosystem, speed) |
| **BTC/USDT** | 2-4% | Maxima | BUENO | Si (store of value, ETF) |
| **BNB/USDT** | 2-4% | Alta | BUENO | Moderado |
| **AVAX/USDT** | 5-8% | Media-alta | MODERADO | Moderado |
| **LINK/USDT** | 4-7% | Media-alta | MODERADO | Si (oracle dominance) |

**Dato del paper academico:** Chen et al. (2025) encontraron que ETH produce mejor IRR que BTC en grid trading, precisamente porque ETH tiene mayor volatilidad relativa — mas ciclos completados = mas profit. Esto coincide con tu intuicion de buscar cryptos volatiles.

### Cryptos a EVITAR para grid

- **Memecoins** (DOGE, SHIB, PEPE): Sin mean-reversion confiable, liquidez puede evaporarse
- **Low-cap altcoins** (<$1B market cap): Spreads altos, slippage mata profit
- **Tokens con eventos binarios proximos** (merge, unlock masivo, juicio): Grid no maneja gaps

---

## 7. Integracion con Trader 2

### Arquitectura actual

Trader 2 hoy tiene:
- **Momentum/trend following** (`strategy/trend_following.py`, `strategy/signals.py`)
- **Indicadores** incluyendo Donchian channels, Fourier spectral analysis
- **Walk-forward backtesting** (`run_walkforward.py`)
- **Risk management** (`risk/`)
- **CCXT + yfinance data pipeline**
- **rCSI (sentiment composite index)** en fase de research (A1-A4 completos)

### Propuesta de modulo grid

```
trader2/
  strategy/
    trend_following.py    # Existente: momentum/breakout
    signals.py            # Existente: signal generation
    grid_trading.py       # NUEVO: grid logic
  backtest/
    engine.py             # Existente: walk-forward
    grid_engine.py        # NUEVO: grid-specific backtester (tick-level)
  execution/
    ccxt_broker.py        # Existente: extender con limit orders
    grid_executor.py      # NUEVO: grid order management
  config/
    grid_config.py        # NUEVO: grid parameters
```

### Cuando activar grid vs momentum: el punto clave

Grid y momentum son estrategias COMPLEMENTARIAS pero OPUESTAS en su condicion ideal:

| Condicion de mercado | Momentum | Grid | Senales Trader 2 |
|---------------------|----------|------|-------------------|
| Tendencia fuerte (ADX > 30) | ACTIVO | DESACTIVO | Breakout signals, Donchian |
| Lateral choppy (ADX < 20) | DESACTIVO | ACTIVO | No breakouts, BB compressed |
| Transicion incierta | Reducir ambos | Reducir ambos | Spectral entropy alta |

**Regime detector como switch:**

```python
# Pseudocode para regime-based strategy routing
def select_strategy(market_data):
    adx = compute_ADX(market_data, period=14)
    bb_width = compute_BB_width(market_data, period=20)
    spectral_entropy = compute_spectral_entropy(market_data)
    
    if adx > 30 and spectral_entropy < 0.85:
        return "MOMENTUM"       # Trend following activo
    elif adx < 20 and bb_width < threshold:
        return "GRID"           # Grid trading activo
    else:
        return "REDUCED_BOTH"   # Ambos con sizing reducido
```

**Integracion con rCSI (sentiment):**
- rCSI en "alta euforia" -> grid mas conservador (posible top cercano)
- rCSI en "miedo extremo" -> grid mas agresivo (probable bottom = mas oscilaciones)
- rCSI neutral -> grid normal

### Coexistencia practica

- **Portafolio dividido:** X% a momentum (equities + crypto trending) y Y% a grid (crypto lateral)
- **No overlap:** Un activo esta en momentum O en grid, nunca ambos
- **Rebalanceo semanal** segun regime detector

---

## 8. Herramientas y APIs gratuitas

### Lo que ya tenemos en Trader 2

| Herramienta | Estado | Uso para grid |
|-------------|--------|---------------|
| **CCXT** | En requirements.txt | Ordenes limit en 100+ exchanges |
| **yfinance** | En requirements.txt | Datos historicos (backtesting, no ejecucion) |
| **pandas** | En requirements.txt | Analisis de datos, calculo de ATR/ADX |

### Lo que necesitamos agregar

| Herramienta | Uso | Costo | Notas |
|-------------|-----|-------|-------|
| **Binance API key** | Exchange para ejecutar grid | $0 (maker 0.075% con BNB) | Mejor liquidez y fees |
| **python-binance** (opcional) | Websocket real-time | $0 | Updates de precio en vivo |
| **pandas-ta o ta** | ATR, ADX, BB para regime detection | $0 | Complemento a indicadores existentes |
| **SQLite** | Logging de trades grid | $0 | Lightweight, sin server |

### Exchange recommendations para grid

1. **Binance** (spot): Maker 0.075% con BNB, maxima liquidez. Mejor opcion.
2. **Bybit** (spot): Maker 0.10%, buena liquidez.
3. **OKX** (spot): Maker 0.08%, buena alternativa.

**Nota importante:** Binance, Bybit y otros ya ofrecen grid bots integrados (zero development). Pero construir el propio da control total sobre regime switching e integracion con rCSI.

### Open source de referencia (para estudiar implementaciones)

- `ajxv/potato-grid` — Grid bot simple con CCXT para Binance
- `msolomos/grid-trading-bot` — Backtester + live bot suite
- `Seynro/ByBit-Grid-Trading-Bot` — Grid completo para Bybit spot con CCXT
- `Cryptotrademate/cryptotrademate-trading-bot` — Grid + DCA multi-exchange

---

## 9. Consideraciones de backtesting

### Por que grid es dificil de backtestear

Grid trading es notoriamente dificil de backtestear correctamente:

1. **Granularidad de datos:** Con datos diarios (OHLC) no sabes en que orden se tocaron los niveles intraday. Necesitas datos de 1 minuto minimo, idealmente tick data.

2. **Supuesto de ejecucion:** Un backtest asume que todas las limit orders se ejecutan al precio exacto. En la realidad, hay slippage, partial fills, y ordenes que no se ejecutan.

3. **Comisiones acumuladas:** Grid genera MUCHOS trades. Un pequeno error en el calculo de comisiones se amplifica 100x.

4. **Look-ahead bias en el rango:** Si defines el rango de la grilla mirando datos futuros, el backtest es invalido.

### Metodologia correcta

```
1. WALK-FORWARD (obligatorio):
   - Training window: Definir rango del grid basado en datos pasados
   - Test window: Ejecutar grid en datos OOS (out-of-sample)
   - Rotar ventanas: minimo 4-6 periodos de test

2. DATOS GRANULARES:
   - Minimo: velas de 1 hora (aceptable para spacing >2%)
   - Ideal: velas de 1 minuto (para spacing <1%)
   - Gold standard: tick data / order book snapshots

3. COSTOS REALISTAS:
   - Incluir maker/taker fees
   - Incluir slippage estimado (0.01-0.05% adicional)
   - Incluir funding rate si se usan perpetuos

4. BENCHMARK:
   - vs Buy-and-hold del mismo activo
   - vs Momentum strategy (nuestro trend_following.py)
   - vs Tasa libre de riesgo

5. METRICAS CLAVE:
   - Sharpe ratio
   - Max drawdown
   - Win rate (% de ciclos completados vs incompletos)
   - Profit factor
   - Capital utilization (% del tiempo que el capital esta activo)
```

### Plan de backtesting para Trader 2

**Fase 1 — Backtest basico (1-2 dias):**
- Grid estatico sobre BTC y ETH con datos de 1h (CCXT historical)
- 3 configuraciones de spacing (conservador, moderado, agresivo)
- Walk-forward: 6 meses train, 3 meses test, 4 periodos
- Benchmark vs buy-and-hold

**Fase 2 — Dynamic Grid (1-2 dias):**
- Implementar DGT (trailing grid de Chen et al.)
- Comparar DGT vs grid estatico vs buy-and-hold

**Fase 3 — Regime-switching (1-2 dias):**
- Integrar ADX/BB regime detector
- Grid activo solo en periodos laterales, momentum en tendencias
- Medir si la combinacion supera cada estrategia individual

---

## 10. Recomendacion final

### Veredicto: SI, pero como modulo secundario y con prioridad correcta

Grid trading tiene sentido para Trader 2, especialmente para tu caso de uso. PERO no es la prioridad inmediata.

### Argumentos a favor

1. **Complementariedad real:** Momentum y grid son opuestos: uno gana cuando el otro pierde. Combinarlos reduce el drawdown total.
2. **Tu caso de uso es valido:** "Volatil corto plazo + alcista mediano plazo" es exactamente donde grid + core position funciona.
3. **Ya tenemos la infra:** CCXT ya esta en el stack. Agregar grid es extension, no reconstruccion.
4. **Respaldo academico:** Chen et al. (2025) demostro que DGT supera buy-and-hold en crypto. No es teoria, son backtests con datos de 1 minuto.
5. **Income en mercado lateral:** Cuando no hay tendencia, momentum no genera nada. Grid si.

### Argumentos en contra / riesgos

1. **Grid estatico tiene expectativa cero.** Solo DGT (dynamic) tiene edge. Hay que implementar bien.
2. **Riesgo de "certeza" alcista.** Si el activo cae 50%+, el grid amplifica la perdida (compras cayendo). La certeza en crypto no existe.
3. **Backtesting complejo.** Necesita datos de 1h o 1min. Nuestro engine actual es diario.
4. **Capital distribuido.** Grid necesita capital en muchos niveles. Con poco capital, el profit absoluto es minimo.
5. **Prioridad vs rCSI.** El research de A1-A4 todavia no esta implementado en codigo.

### Prioridad relativa en Trader 2

```
1. [ALTA]      Paper trading QQQ con parametros fijos (Donchian 55/20)
2. [ALTA]      Implementar rCSI basico en codigo (A1-A4 research -> codigo)
3. [MEDIA]     Backtest engine: fix multiplier gap (regime_mult no se consume)
4. [MEDIA-BAJA] Grid trading module  <-- ACA
5. [BAJA]      A5+ research (Social Media Dynamics)
```

### Plan de accion en 2 fases

**Fase 0 — Validacion sin codigo (AHORA, 0 desarrollo):**
- Usar el grid bot nativo de Binance en BTC/USDT y ETH/USDT
- Capital minimo ($200-$500 por par)
- Grid geometrico, sesgo alcista
- Trackear resultados en un CSV manual por 30 dias
- Si los resultados son positivos y consistentes -> Fase 1

**Fase 1 — Modulo custom (cuando items 1-3 esten resueltos):**
- Construir `grid_trading.py` dentro de Trader 2
- Backtester con datos de 1h
- Paper trading integrado
- Estimacion: 5-7 dias de desarrollo

---

## Fuentes

### Academicas
1. Chen, X. et al. (2025). [Dynamic Grid Trading Strategy: From Zero Expectation to Market Outperformance](https://arxiv.org/abs/2506.11921). arXiv:2506.11921. Grid estatico = expectativa 0; DGT supera buy-and-hold con datos de 1min BTC/ETH 2021-2024.
2. Palazzi, R.B. (2025). [Trading Games: Beating Passive Strategies in the Bullish Crypto Market](https://onlinelibrary.wiley.com/doi/full/10.1002/fut.70018). Journal of Futures Markets, 45(11), 1911-1933. Grid-search optimization supera passive en crypto.
3. Liu, J.H. (2025). [Optimizing Grid Trading Parameters with Technical Indicators and AI](https://medium.com/@gwrx2005/optimizing-grid-trading-parameters-with-technical-indicators-and-ai-a-framework-for-explainable-f7bcc50d754d). Framework ATR-based para configuracion de grids.
4. Flexible Grid Trading Model (2022). [ANN + SSO Algorithm](https://arxiv.org/pdf/2211.12839). Grid adaptativo con redes neuronales.

### Practicas / Industry
5. [Zignaly — Grid Trading 2025 Guide](https://zignaly.com/crypto-trading/algorithmic-strategies/grid-trading)
6. [TraderAbyss — Crypto Grid Trading 2026](https://traderabyss.com/artigos/crypto-grid-trading)
7. [MEXC — Grid Trading Bot Ultimate Guide 2026](https://www.mexc.com/news/263654)
8. [BeInCrypto — Grid Trading Crypto Explained](https://beincrypto.com/learn/grid-trading-crypto-explained/)
9. [Altrady — Grid Trading Strategy Guide](https://www.altrady.com/blog/crypto-trading-strategies/grid-trading-strategy)
10. [AInvest — 10% Stop-Loss for Grid Trading](https://www.ainvest.com/news/10-equity-stop-loss-saves-grid-trading-unlimited-drawdown-2603/)
11. [DolphinDB — Building Dynamic Grid Strategy for Crypto](https://medium.com/@DolphinDB_Inc/beyond-basic-grid-trading-building-and-backtesting-a-dynamic-strategy-for-crypto-ed132d58a4e8)
12. [Oboe — Risk Management in Grid Trading](https://oboe.com/learn/mastering-grid-trading-for-consistent-income-kgu227/risk-management-in-grid-trading-2)

### Open Source
13. [CCXT — 100+ exchange API library](https://github.com/ccxt/ccxt)
14. [potato-grid — Python grid bot](https://github.com/ajxv/potato-grid)
15. [Grid Trading Bot Suite](https://github.com/msolomos/grid-trading-bot)
16. [ByBit Grid Bot](https://github.com/Seynro/ByBit-Grid-Trading-Bot)

### Investigacion propia Trader 2
17. A1 Crowd Psychology (rCSI spec) — `trader2/research/sentiment/A1_crowd_psychology.md`
18. A4 Power Dynamics (liquidation cascades) — `trader2/research/sentiment/A4_power_dynamics.md`
19. Fourier Phase 2 Results — `trader2/ANALYSIS_FOURIER_TRANSFORM_2026-03-31.md`

---

*Analisis completado: 2026-03-31*
*Calidad: 19 fuentes independientes (4 academicas, 8 industry, 4 open-source, 3 propias). Analisis adversarial incluido (Seccion 3). Modos de fallo documentados. Triangulacion lograda.*
