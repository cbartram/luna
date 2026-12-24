import {NOT_RECORDED, momentOf, TimeChart} from './chart.js';
import {create, setText} from './dom.js';
import {compact, duration, number} from './format.js';
import {Grid, botColumn} from './grid.js';
import {ask} from './insight.js';
import {Change, ItemName, changeOf, kindMark} from './trade.js';
import {search} from './words.js';

const HOUR_MILLIS = 3_600_000;

/**
 * How many items the table shows at once.
 */
const MOST_ITEMS = 100;

/**
 * How many trades the list of the latest ones shows.
 */
const MOST_LATEST = 40;

/**
 * Puts the hours with trades into the places of a chart that begins with the hour in which the chosen time starts.
 *
 * @param hourly The hours of the route, each with its `time`.
 * @param time When the answer was true, in epoch milliseconds.
 * @param hours How far back the answer goes.
 * @param since From when on the records are complete, or undefined without any.
 * @param handSince From when on trades by hand are recorded, which is when guide prices are, or undefined if that is not
 *     known.
 * @returns {{from: number, places: number, entries: object[], unrecorded: number, handUnrecorded: number}} An
 *     entry is undefined for an hour without a trade. `unrecorded` and `handUnrecorded` are how many places at the start
 *     ended before the records of the exchange and of trades by hand begin.
 */
export function hoursOf(hourly, time, hours, since, handSince) {
  const from = Math.floor((time - hours * HOUR_MILLIS) / HOUR_MILLIS) * HOUR_MILLIS;
  const places = hours + 1;
  const entries = Array(places).fill(undefined);
  for (const hour of hourly) {
    const place = Math.round((hour.time - from) / HOUR_MILLIS);
    if (place >= 0 && place < places) {
      entries[place] = hour;
    }
  }
  const before = at => at === undefined ? 0 : Math.min(places, Math.max(0, Math.floor((at - from) / HOUR_MILLIS)));
  return {from, places, entries, unrecorded: before(since), handUnrecorded: before(handSince)};
}

/**
 * The value traded in each place of the chart, on the exchange or by hand. An hour without a trade is 0, or null where
 * it is from before the records of its kind.
 *
 * @param {{entries: object[], unrecorded: number}} hours What {@link hoursOf} found.
 * @param kind `exchange` or `hand`.
 */
export function valuesOf({entries, unrecorded, handUnrecorded}, kind) {
  const before = kind === 'exchange' ? unrecorded : handUnrecorded;
  return Array.from(entries, (entry, place) =>
      place < before && !(entry?.[kind].trades > 0) ? null : entry?.[kind].value ?? 0);
}

/**
 * Puts the trades of the exchange and those by hand into one list, with the newest first. Each entry says with `deal`
 * whether it is one of the exchange.
 *
 * @param deals The latest trades of the exchange.
 * @param trades The latest trades of both kinds, of which only those by hand are taken.
 */
export function latestOf(deals, trades, most = MOST_LATEST) {
  return [...deals.map(deal => ({...deal, deal: true})), ...trades.filter(trade => !trade.exchange)]
      .sort((a, b) => b.time - a.time)
      .slice(0, most);
}

/**
 * What it costs to buy at once above what a sale at once brings, or undefined without both offers.
 */
function gapOf({bestBuy, bestSell}) {
  return bestBuy === undefined || bestSell === undefined ? undefined : bestSell - bestBuy;
}

const coins = value => value === undefined ? '' : compact(value);

const exactCoins = value => value === undefined ? undefined : `${number(value)} coins`;

/**
 * A column with a number, which the table can sort by.
 */
function amount(sort, title, value, hint = item => value(item) === undefined ? undefined : number(value(item))) {
  return {sort, title, number: true, value, text: item => coins(value(item)), hint};
}

const price = (sort, title, value) => amount(sort, title, value, item => exactCoins(value(item)));

const ITEM_COLUMNS = [
  {sort: 'name', title: 'Item', named: true, value: ({name}) => name, make: () => new ItemName()},
  price('buy', 'Best buy', ({bestBuy}) => bestBuy),
  price('sell', 'Best sell', ({bestSell}) => bestSell),
  {
    sort: 'gap',
    title: 'Gap',
    number: true,
    value: gapOf,
    text: item => coins(gapOf(item)),
    // Offers cross only while one of them waits for its owner.
    hint: item => gapOf(item) === undefined ? undefined : gapOf(item) < 0
        ? `${number(gapOf(item))} coins. Offers whose owners are away are paused, so these do not trade.`
        : `${number(gapOf(item))} coins from the best buy to the best sell`,
  },
  amount('wanted', 'Wanted', ({wanted}) => wanted),
  amount('offered', 'On offer', ({offered}) => offered),
  amount('traded', 'Traded', ({quantity}) => quantity,
      ({quantity, trades}) => `${number(quantity)} in ${number(trades)} ${trades === 1 ? 'trade' : 'trades'}`),
  price('value', 'Value', ({value}) => value),
  price('last', 'Last price', ({lastPrice}) => lastPrice),
  price('guide', 'Guide price', ({guide}) => guide),
  {
    sort: 'change',
    title: 'Change',
    number: true,
    value: ({guide, before}) => before > 0 ? (guide - before) / before : undefined,
    make: () => {
      const change = new Change();
      return {element: change.element, update: ({guide, before}) => change.update({price: guide, before})};
    },
  },
];

const oneSidedColumns = priceTitle => [
  {title: 'Item', named: true, make: () => new ItemName()},
  {title: 'Quantity', number: true, text: ({quantity}) => compact(quantity), hint: ({quantity}) => number(quantity)},
  {title: 'Offers', number: true, text: ({offers}) => number(offers)},
  {title: priceTitle, number: true, text: ({price}) => compact(price), hint: ({price}) => exactCoins(price)},
];

const coinColumn = (title, key, hint) => ({title, number: true, text: trader => compact(trader[key]),
  hint: trader => `${exactCoins(trader[key])}${hint ?? ''}`});

/**
 * The tiles above the charts. `read` takes the totals or the offers of a time, `before` says where the earlier value
 * is, and `shown` when the tile is there at all.
 */
const TILES = [
  {title: 'Trades', read: ({totals}) => totals.all.trades, before: ({before}) => before?.all.trades,
    parts: ({totals}) => [totals.exchange.trades, totals.hand.trades]},
  {title: 'Value traded', read: ({totals}) => totals.all.value, before: ({before}) => before?.all.value,
    parts: ({totals}) => [totals.exchange.value, totals.hand.value], unit: ' coins'},
  {title: 'Open offers', offers: true, read: ({now}) => now.openOffers, before: ({openBefore}) => openBefore?.openOffers,
    note: ({now}) => `${number(now.buyOffers)} to buy, ${number(now.sellOffers)} to sell`},
  {title: 'Coins in offers', offers: true, unit: ' coins', read: ({now}) => now.coinsHeld,
    before: ({openBefore}) => openBefore?.coinsHeld, note: () => 'Held for bots'},
  {title: 'Goods in offers', offers: true, unit: ' coins', read: ({now}) => now.goodsValue,
    before: ({openBefore}) => openBefore?.goodsValue, note: () => 'Held for bots, at guide price'},
  {title: 'Offers that fill', offers: true, read: ({totals}) => totals.filledShare,
    before: ({before}) => before?.filledShare, write: share => `${Math.round(100 * share)}%`,
    note: ({totals}) => totals.endedOffers === 0 ? 'No offer of a bot has ended'
        : `${number(totals.filledOffers)} of ${number(totals.endedOffers)} ended offers`},
  {title: 'Median time to fill', offers: true, read: ({totals}) => totals.medianFillSeconds,
    before: ({before}) => before?.medianFillSeconds, write: seconds => seconds < 1 ? 'Under 1 s' : duration(seconds * 1000),
    note: ({totals}) => totals.medianFillSeconds === undefined ? 'No offer has filled' : 'From placed to filled'},
  {title: 'Tax removed', unit: ' coins', read: ({totals}) => totals.tax, before: ({before}) => before?.tax,
    shown: ({taxOn, totals}) => taxOn || totals.tax > 0},
];

/**
 * Says how a number changed since it was `earlier`, or an empty text where there is nothing to compare with.
 *
 * @param write Writes a value.
 */
export function changeText(earlier, value, write = compact) {
  if (earlier === undefined || value === undefined) {
    return '';
  }
  if (write(value) === write(earlier)) {
    return 'Same as before';
  }
  const arrow = value > earlier ? '\u25b2' : '\u25bc';
  // Nothing has no percentage, and neither a share nor a time reads well as one.
  const by = earlier === 0 || write !== compact ? '' : ` ${changeOf(earlier, value)}`;
  return `${arrow}${by} from ${write(earlier)}`;
}

/**
 * One number at the top, with what it consists of and how it changed.
 */
class Tile {

  #value = create('p', {className: 'value'});

  #note = create('p', {className: 'soft'});

  #change = create('p', {className: 'soft since-before'});

  element;

  #tile;

  constructor(tile) {
    this.#tile = tile;
    this.element = create('li', {className: 'panel'}, create('h3', {}, tile.title), this.#value, this.#note,
        this.#change);
  }

  update(market) {
    const {read, before, parts, note, write = compact, unit = '', shown} = this.#tile;
    const value = read(market);
    this.element.hidden = shown !== undefined && !shown(market);
    setText(this.#value, value === undefined ? 'None yet' : write(value));
    this.#value.dataset.hint = value === undefined || write !== compact ? '' : `${number(value)}${unit}`;
    if (parts) {
      const [exchange, hand] = parts(market);
      const [onExchange, byHand] = [kindMark(true, `${compact(exchange)} on the exchange`),
        kindMark(false, `${compact(hand)} by hand`)];
      onExchange.dataset.hint = `${number(exchange)}${unit}`;
      byHand.dataset.hint = `${number(hand)}${unit}`;
      this.#note.replaceChildren(onExchange, ' ', byHand);
    } else {
      setText(this.#note, note?.(market) ?? '');
    }
    const text = changeText(before(market), value, write);
    this.#change.hidden = text === '';
    setText(this.#change, text);
    this.#change.dataset.hint = text === '' || write !== compact ? '' : `${number(before(market))}${unit} before`;
  }
}

/**
 * What the economy page shows about the Grand Exchange: its numbers, the volume over time, the items, what is out of
 * balance, and who trades the most.
 *
 * @author cbartram
 */
export class ExchangeView {

  #find;

  #changed;

  #tiles = TILES.map(tile => new Tile(tile));

  #volume;

  #items;

  #wanted;

  #offered;

  #traders;

  #search;

  /**
   * The answer about the whole market, or undefined before the first.
   */
  market;

  #listed = [];

  #problem;

  /**
   * Counts what was asked, so that an answer to an older question is dropped.
   */
  #asked = 0;

  /**
   * @param find Finds an element of the page.
   * @param changed Called when something should be shown again.
   */
  constructor(find, changed) {
    this.#find = find;
    this.#changed = changed;
    find('#exchange-facts').append(...this.#tiles.map(({element}) => element));
    this.#volume = new TimeChart(find('#volume-chart'));
    this.#items = new Grid(find('#exchange-items'), ({id}) => id, ITEM_COLUMNS, 'No such item.',
        {column: 'value', descending: true, sorted: changed});
    this.#wanted = new Grid(find('#wanted'), ({id}) => id, oneSidedColumns('Highest bid'), 'Nothing is missing.');
    this.#offered = new Grid(find('#offered'), ({id}) => id, oneSidedColumns('Lowest ask'),
        'Everything on offer has a buyer.');
    this.#traders = new Grid(find('#traders'), ({username}) => username, [
      botColumn('Bot', ({username}) => username),
      {title: 'Trades', number: true, text: ({trades}) => number(trades)},
      coinColumn('Bought', 'bought'),
      coinColumn('Sold', 'sold', ', after tax'),
      coinColumn('Value', 'value'),
      coinColumn('Profit', 'profit', '. Sales after tax less what the same number of items cost on the exchange.'),
    ], 'No bot has traded on the exchange in this time.');
    this.#search = find('#exchange-search');
    this.#search.addEventListener('input', changed);
  }

  /**
   * What somebody chose, as texts for the address.
   */
  get state() {
    return {find: this.#search.value.trim(), sort: this.#items.order};
  }

  set state({find = '', sort = ''}) {
    if (find !== this.#search.value.trim()) {
      this.#search.value = find;
    }
    this.#items.order = sort;
  }

  /**
   * Asks both routes. An answer is dropped if they were asked again by then.
   *
   * @param hours The chosen hours.
   */
  async load(hours) {
    const asked = ++this.#asked;
    const [market, items] = await Promise.all([ask(`/api/exchange?hours=${hours}`),
      ask(`/api/exchange/items?hours=${hours}`)]);
    if (asked !== this.#asked) {
      return;
    }
    this.#problem = market.problem ?? items.problem;
    if (market.answer && items.answer) {
      this.market = market.answer;
      this.#listed = items.answer.items;
    } else if (this.market?.hours !== Number(hours)) {
      // Numbers about another time must not stand under this one.
      this.market = undefined;
    }
    this.#changed();
  }

  /**
   * @param handSince From when on trades by hand are recorded.
   */
  render(handSince) {
    const {market} = this;
    const state = this.#find('#exchange-state');
    const since = this.#find('#exchange-since');
    const found = market !== undefined;
    // Nothing was ever offered or traded there, as far as the records and the offers tell.
    const used = found && (this.#listed.length > 0 || market.now.openOffers > 0 || market.now.coinsHeld > 0
        || market.totals.exchange.trades > 0 || market.totals.endedOffers > 0);
    for (const part of ['#exchange-facts', '#volume-panel']) {
      this.#find(part).hidden = !found;
    }
    for (const part of ['#items-panel', '#wanted-panel', '#offered-panel', '#traders-panel']) {
      this.#find(part).hidden = !used;
    }
    const line = this.#problem !== undefined ? `The exchange could not be read. ${this.#problem}`
        : !found ? 'Asking the exchange.'
        : !market.enabled ? `The Grand Exchange is off.${used ? ' No new offers can be placed.' : ''}`
            : market.totals.exchange.trades === 0 ? 'Nothing was traded on the exchange in this time.' : '';
    state.hidden = line === '';
    setText(state, line);
    const late = found && market.since !== undefined
        && market.since > market.time - market.hours * HOUR_MILLIS + 60_000;
    since.hidden = !late;
    setText(since, late ? `The numbers about the exchange are complete from ${momentOf(market.since)}.` : '');
    if (!found) {
      return;
    }
    for (const tile of this.#tiles) {
      tile.update(market);
    }
    if (!used) {
      for (const tile of this.#tiles.filter((_, index) => TILES[index].offers)) {
        tile.element.hidden = true;
      }
    }
    this.#showVolume(market, handSince);
    this.#showItems();
    this.#wanted.show(market.wanted);
    this.#offered.show(market.offered);
    this.#traders.show(market.traders);
  }

  #showVolume({time, hours, hourly, totals, since}, handSince) {
    const none = totals.all.trades === 0;
    this.#find('#volume-none').hidden = !none;
    this.#find('#volume-chart').hidden = none;
    const found = hoursOf(hourly, time, hours, since, handSince);
    const {from, places, entries, unrecorded, handUnrecorded} = found;
    const series = (name, kind) => ({
      name,
      color: `var(--${kind})`,
      unrecorded: kind === 'hand' ? handUnrecorded : unrecorded,
      unrecordedText: kind === 'hand' ? NOT_RECORDED : undefined,
      values: valuesOf(found, kind),
      more: place => {
        const trades = entries[place]?.[kind].trades ?? 0;
        const tax = kind === 'exchange' ? entries[place]?.tax ?? 0 : 0;
        return [`${number(trades)} ${trades === 1 ? 'trade' : 'trades'}`,
          ...tax > 0 ? [`${number(tax)} coins of tax`] : []];
      },
    });
    this.#volume.show({
      name: 'Value traded for each hour',
      from,
      seconds: HOUR_MILLIS / 1000,
      places,
      stacked: true,
      bars: true,
      unrecorded: unrecorded || handUnrecorded,
      unrecordedText: unrecorded ? 'Exchange not recorded' : NOT_RECORDED,
      fitTimes: true,
      series: [series('On the exchange', 'exchange'), series('By hand', 'hand')],
      text: number,
      scale: compact,
    });
  }

  #showItems() {
    const text = this.#search.value.trim();
    const items = this.#items.sorted(text === '' ? this.#listed : search(this.#listed, text));
    this.#items.show(items.slice(0, MOST_ITEMS));
    const what = text === '' ? items.length === 1 ? 'item with an offer or a trade' : 'items with offers or trades'
        : items.length === 1 ? 'item found' : 'items found';
    setText(this.#find('#exchange-items-note'), `${number(items.length)} ${what}`
        + `${items.length > MOST_ITEMS ? `, of which ${MOST_ITEMS} are shown` : ''}.`);
  }
}
