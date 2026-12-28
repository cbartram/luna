import {NOT_RECORDED, TimeChart, momentOf} from './chart.js';
import {hoursOf, valuesOf} from './exchange.js';
import {create, setText} from './dom.js';
import {Change, kindMark} from './trade.js';
import {ago, compact, number} from './format.js';
import {Grid, botColumn} from './grid.js';
import {ItemIcon} from './icons.js';
import {InsightPage, ask} from './insight.js';
import {ItemMarket, keyed, usedOnExchange} from './market.js';
import {ItemSources} from './sources.js';
import {SpanChoice} from './spans.js';

const REFRESH_SECONDS = 60;

const HOUR_MILLIS = 3_600_000;

const COINS = 995;

/**
 * How many trades the list of the latest ones shows.
 */
const MOST_TRADES = 40;

/**
 * A bar of trades that is thinner than this cannot be pointed at, so the bars of a week then stand for more hours.
 */
const THINNEST_BAR = 4;

const fine = new Intl.NumberFormat('en', {notation: 'compact', maximumSignificantDigits: 4});

/**
 * The minutes that a step of the price chart stands for, by the hours of the span.
 */
const PRICE_MINUTES = {24: 10, 168: 60};

/**
 * Finds the price at each step of a chart. It stays the same until the next change, and steps before the first known
 * price are null.
 *
 * @param points Each new price with its `time`, with the oldest first.
 * @param before The price before the first of them.
 * @param since From when on prices are known.
 * @param from When the first step begins, in epoch milliseconds.
 * @param step How long each step takes.
 * @param places How many steps there are.
 */
export function pricesOver(points, before, since, from, step, places) {
  let next = 0;
  let price = before;
  return Array.from({length: places}, (_, place) => {
    const until = from + (place + 1) * step;
    while (next < points.length && points[next].time < until) {
      price = points[next++].price;
    }
    return until <= since ? null : price;
  });
}

/**
 * Splits the hours of trades into those of the exchange and those by hand, as {@link hoursOf} takes them.
 *
 * @param volume The hours with any trades, each with the `time` it began, and `trades` and `amount` of both kinds, of
 *     which `exchangeTrades` and `exchangeAmount` were on the exchange.
 */
export function kindsOf(volume) {
  return volume.map(({time, trades, amount, exchangeTrades, exchangeAmount}) => ({
    time,
    exchange: {trades: exchangeTrades, value: exchangeAmount},
    hand: {trades: trades - exchangeTrades, value: amount - exchangeAmount},
  }));
}

/**
 * Sums up the places of a chart in longer steps.
 *
 * @param found What {@link hoursOf} found.
 * @param step How many places each new one takes.
 */
export function inStepsOf({from, places, entries, unrecorded, handUnrecorded}, step) {
  const sum = (hours, kind) => ({
    trades: hours.reduce((all, hour) => all + hour[kind].trades, 0),
    value: hours.reduce((all, hour) => all + hour[kind].value, 0),
  });
  return {
    from,
    places: Math.ceil(places / step),
    entries: Array.from({length: Math.ceil(places / step)}, (_, place) => {
      const hours = entries.slice(place * step, (place + 1) * step).filter(Boolean);
      return hours.length === 0 ? undefined : {exchange: sum(hours, 'exchange'), hand: sum(hours, 'hand')};
    }),
    unrecorded: Math.floor(unrecorded / step),
    handUnrecorded: Math.floor(handUnrecorded / step),
  };
}

/**
 * Puts the trades of an item on the exchange and by hand into one list, with the newest first. Each has its `time`,
 * `seller`, `buyer`, `quantity`, the `price` of one in coins, the `tax`, and whether it was on the `exchange`. A trade
 * by hand for more than coins has no price, and `other` names what was given for it.
 *
 * @param id The id of the item.
 * @param deals The latest trades of the exchange, or undefined while it could not be read.
 * @param trades The latest trades of the item of both kinds. Those of the exchange count only without `deals`.
 */
export function tradesOf(id, deals, trades) {
  const fromDeals = (deals ?? []).map(deal => ({...deal, exchange: true}));
  const others = trades.filter(trade => deals === undefined || !trade.exchange).map(trade => {
    const sold = trade.gave.some(stack => stack.id === id);
    const [mine, other] = sold ? [trade.gave, trade.got] : [trade.got, trade.gave];
    const quantity = mine.filter(stack => stack.id === id).reduce((sum, stack) => sum + stack.amount, 0);
    const forCoins = mine.length === 1 && other.length === 1 && other[0].id === COINS;
    return {
      time: trade.time,
      seller: sold ? trade.trader : trade.partner,
      buyer: sold ? trade.partner : trade.trader,
      quantity,
      price: forCoins ? Math.round(other[0].amount / quantity) : undefined,
      value: forCoins ? other[0].amount : undefined,
      other: forCoins ? undefined : other.map(({name, amount}) => `${number(amount)} \u00d7 ${name}`).join(', '),
      tax: trade.tax,
      exchange: trade.exchange === true,
    };
  });
  return [...fromDeals, ...others].sort((a, b) => b.time - a.time).slice(0, MOST_TRADES);
}

/**
 * When a trade was and where.
 */
class When {

  #time = create('span');

  #mark = create('span');

  element = create('span', {className: 'when'}, this.#time, this.#mark);

  #exchange;

  update({age, exchange}) {
    setText(this.#time, ago(age));
    if (this.#exchange !== exchange) {
      this.#exchange = exchange;
      this.#mark.replaceChildren(kindMark(exchange));
    }
  }
}

const TRADE_COLUMNS = [
  {title: 'Time', make: () => new When(), hint: ({time}) => momentOf(time)},
  botColumn('Seller', ({seller}) => seller, 'a player'),
  botColumn('Buyer', ({buyer}) => buyer, 'a player'),
  {title: 'Quantity', number: true, text: ({quantity}) => compact(quantity), hint: ({quantity}) => number(quantity)},
  {title: 'Price', number: true, text: ({price}) => price === undefined ? 'Barter' : number(price),
    hint: ({value, other}) => value === undefined ? `For ${other || 'nothing'}` : `${number(value)} coins in all`},
  {title: 'Tax', number: true, mark: 'tax', text: ({tax}) => tax > 0 ? compact(tax) : '',
    hint: ({tax}) => tax > 0 ? `${number(tax)} coins removed` : undefined},
];

/**
 * What was paid on average by hand in an hour with trades for coins alone, or undefined without any.
 *
 * @param hour An hour of the volume. Its `sold` and `coins` count both kinds, and `exchangeAmount` and `exchangeCoins`
 *     the exchange.
 */
export function paidByHand({sold, coins, exchangeAmount, exchangeCoins}) {
  const amount = sold - exchangeAmount;
  return amount > 0 ? Math.round((coins - exchangeCoins) / amount) : undefined;
}

/**
 * What was paid on average in an hour with trades for coins alone, or undefined without any.
 */
function paidOnAverage({sold, coins}) {
  return sold > 0 ? Math.round(coins / sold) : undefined;
}

/**
 * Puts a price for each hour that has one into the places of a chart, in the middle of the hour.
 *
 * @param hours Each with the `time` it began.
 * @param read Finds the price of an hour, or undefined without one.
 * @param known How many places are not in the future.
 */
export function dotsOver(hours, read, from, step, places, known) {
  const values = Array(places).fill(null);
  for (const hour of hours) {
    const price = read(hour);
    const place = Math.floor((hour.time + HOUR_MILLIS / 2 - from) / step);
    if (price !== undefined && place >= 0 && place < places) {
      values[Math.min(place, known - 1)] = price;
    }
  }
  return values;
}

/**
 * Asks both routes about an item, and the exchange again for the offers of a step that it did not list in full.
 *
 * @param id What the address asks for.
 * @param found The number of the item that an earlier answer of the exchange had, which differs for a bank note.
 * @param hours The chosen hours.
 * @param before The last answer of the page, if any.
 * @param missing Finds the step whose offers have to be asked for with an answer of the exchange.
 * @param ask Asks a route.
 * @returns As {@link ask} does, with the number that was `found`.
 */
export async function askItem({id, found, hours, before, missing, ask}) {
  // Nothing else is a number of an item, and could lead to another route.
  if (!/^\d+$/.test(id)) {
    return {problem: 'There is no item with this number.'};
  }
  const economyOf = item => ask(`/api/economy/items/${item}?hours=${hours}`);
  const exchangeOf = (query = '') => ask(`/api/exchange/items/${id}?hours=${hours}${query}`);
  const known = found ?? id;
  let [economy, market] = await Promise.all([economyOf(known), exchangeOf()]);
  const number = market.answer ? String(market.answer.id) : found;
  // The number of a bank note leads to its item, which the exchange knows.
  if (market.answer && number !== known) {
    economy = await economyOf(number);
  }
  const signedOut = economy.signedOut || market.signedOut;
  const first = economy.answer ?? market.answer;
  if (signedOut || !first) {
    return {signedOut, problem: market.status === 404 ? 'There is no item with this number.' : market.problem};
  }
  // What could not be read stays as it was, if it was about the same time.
  const kept = before?.hours === Number(hours) ? before : undefined;
  const exchange = market.answer ?? kept?.exchange;
  const wanted = exchange && missing(exchange);
  // Offers that were asked for go once the answer about the item lists them all, or they would stay as they were.
  let step = wanted ? kept?.step : undefined;
  let more;
  if (wanted) {
    more = await exchangeOf(`&side=${wanted.type}&price=${wanted.price}`);
    if (more.answer) {
      step = {...wanted, offers: more.answer.offers};
    }
  }
  const unread = [economy, market, ...more ? [more] : []].find(({answer, status}) => !answer && status !== 404);
  return {
    found: number,
    answer: {
      time: first.time,
      hours: first.hours,
      item: economy.status === 404 ? undefined : economy.answer ?? kept?.item,
      unpriced: economy.status === 404,
      exchange,
      step,
    },
    problem: unread?.problem,
  };
}

/**
 * What one item costs, how its price moves, how much of it is traded, and who is buying and selling it on the Grand
 * Exchange. The answer holds that of the economy as `item` and that of the exchange as `exchange`, each undefined where
 * the server has none.
 */
export class ItemPage extends InsightPage {

  #id = '';

  #span = new SpanChoice(this.find('#item-spans'), () => {
    this.refresh();
    this.load();
  });

  #icon = new ItemIcon();

  #body = this.find('#item-body');

  #prices = new TimeChart(this.find('#item-prices'));

  #volume = new TimeChart(this.find('#item-volume'));

  #latest = new Grid(this.find('#item-trades'), ({key}) => key, TRADE_COLUMNS, 'No bot has traded it in this time.');

  /**
   * The number of the item, which differs from the address for a bank note.
   */
  #found;

  /**
   * The changes since an hour, a day and a week ago.
   */
  #changes = ['hour', 'day', 'week'].map(name => {
    const change = new Change();
    const from = create('span', {className: 'soft'});
    this.find(`#item-${name}`).append(change.element, from);
    return {change, from, read: answer => answer[`${name}Ago`]};
  });

  #market = new ItemMarket(selector => this.find(selector), () => this.refresh(), () => this.load());

  #sources = new ItemSources(selector => this.find(selector), () => this.refresh());

  constructor(signedOut) {
    super('item', REFRESH_SECONDS, signedOut);
    this.find('#item-icon').append(this.#icon.element);
  }

  async ask() {
    const id = this.#id;
    // The page does not wait for the drops, which are far more than all else here.
    this.#sources.load();
    const result = await askItem({id, found: this.#found, hours: this.#span.hours, before: this.answer,
      missing: exchange => this.#market.missing(exchange), ask});
    if (id === this.#id) {
      this.#found = result.found ?? this.#found;
    }
    return result;
  }

  get state() {
    return {id: this.#id, hours: this.#span.asked, sort: this.#market.order, ...this.#sources.state};
  }

  set state({id = '', hours, sort = '', rarity, kills}) {
    const changed = id !== this.#id;
    this.#market.order = sort;
    this.#sources.state = {rarity, kills};
    if (!changed && (hours === undefined ? this.#span.asked === undefined : hours === this.#span.hours)) {
      return;
    }
    if (changed) {
      this.#id = id;
      this.answer = undefined;
      this.#body.hidden = true;
      this.#icon.show(undefined);
      this.#market.clear();
      this.#sources.clear();
      this.#found = undefined;
      this.#latest.show([]);
      for (const line of ['#item-exchange-state', '#item-exchange-since']) {
        this.find(line).hidden = true;
      }
      setText(this.find('#item-name'), 'Item');
    }
    this.#span.hours = hours;
    this.load();
  }

  render() {
    const {item, exchange, step, unpriced, time} = this.answer;
    const {id, name} = item ?? exchange;
    this.#body.hidden = false;
    this.#icon.show({id, amount: 1});
    setText(this.find('#item-name'), name);
    for (const part of ['#item-facts', '#item-columns']) {
      this.find(part).hidden = !item;
    }
    this.#market.show(exchange, step);
    this.#sources.show(id);
    this.#showState(exchange, unpriced, name);
    if (item) {
      const used = exchange !== undefined && usedOnExchange(exchange);
      this.#showFacts(item);
      this.#showPrices(item, used ? exchange : undefined);
      this.#showVolume(item, used ? exchange : undefined);
    }
    const trades = tradesOf(id, exchange?.latest, item?.latest ?? []);
    this.find('#item-latest-panel').hidden = !item && trades.length === 0;
    this.find('#item-trades').classList.toggle('untaxed', !trades.some(({tax}) => tax > 0));
    this.#latest.show(keyed(trades, ({time, seller, buyer, price}) => `${time} ${seller} ${buyer} ${price}`)
        .map(trade => ({...trade, age: time - trade.time})));
  }

  /**
   * Says in one line why something about the exchange is missing, and from when on its numbers are complete.
   */
  #showState(exchange, unpriced, name) {
    let line = '';
    if (exchange === undefined) {
      line = 'The exchange could not be read.';
    } else if (!exchange.tradeable) {
      line = `${name} cannot be traded on the Grand Exchange.`;
    } else if (!exchange.enabled) {
      line = `The Grand Exchange is off.${usedOnExchange(exchange) ? ' No new offers can be placed.' : ''}`;
    } else if (!usedOnExchange(exchange)) {
      line = 'Nothing of it is offered on the Grand Exchange, and nothing was traded there in the last 7 days.'
          + (exchange.buyLimit === undefined ? '' : ` The buy limit is ${number(exchange.buyLimit)} in 4 hours.`);
    }
    if (exchange !== undefined && unpriced) {
      line = `${line} No price of it is known yet.`.trim();
    }
    const state = this.find('#item-exchange-state');
    state.hidden = line === '';
    setText(state, line);
    const late = exchange !== undefined && usedOnExchange(exchange) && exchange.since !== undefined
        && exchange.since > exchange.time - exchange.hours * HOUR_MILLIS + 60_000;
    const since = this.find('#item-exchange-since');
    since.hidden = !late;
    setText(since, late ? `The numbers about the exchange are complete from ${momentOf(exchange.since)}.` : '');
  }

  #showFacts(answer) {
    const {hours, price, before, low, high, trades, amount, value, volume} = answer;
    setText(this.find('#item-price'), `${number(price)} gp`);
    setText(this.find('#item-trend'), `${trendOf(price, before)} over ${hours === 24 ? '24 hours' : '7 days'}`);
    for (const {change, from, read} of this.#changes) {
      const past = read(answer);
      change.update({price, before: past});
      setText(from, past === undefined ? 'Not known yet' : `from ${number(past)}`);
    }
    const span = hours === 24 ? '24 hours' : '7 days';
    setText(this.find('#item-range'), `${number(low)} to ${number(high)}`);
    setText(this.find('#item-range-note'), `in ${span}`);
    setText(this.find('#item-traded'), number(amount));
    setText(this.find('#item-traded-note'), `in ${number(trades)} ${trades === 1 ? 'trade' : 'trades'}, worth ${compact(value)}`);
    const sold = volume.reduce((sum, hour) => sum + hour.sold, 0);
    const coins = volume.reduce((sum, hour) => sum + hour.coins, 0);
    setText(this.find('#item-paid'), sold === 0 ? 'None sold' : `${number(Math.round(coins / sold))} gp`);
    setText(this.find('#item-paid-note'), sold === 0 ? 'for coins alone' : `each, for ${number(sold)} sold for coins alone`);
  }

  /**
   * @param exchange The answer about the exchange, or undefined while nothing of the item is there.
   */
  #showPrices({time, hours, name, before, pricesSince, points, volume}, exchange) {
    const step = PRICE_MINUTES[hours] * 60_000;
    const until = (Math.floor(time / HOUR_MILLIS) + 1) * HOUR_MILLIS;
    // It has one more hour than the span, which starts within an hour.
    const from = until - (hours + 1) * HOUR_MILLIS;
    const places = (until - from) / step;
    // Nothing is known about the steps after the one that is running.
    const known = Math.floor((time - from) / step) + 1;
    const guide = pricesOver(points, before, pricesSince, from, step, places)
        .map((price, place) => place < known ? price : null);
    const dots = (entries, read) => dotsOver(entries, read, from, step, places, known);
    const since = exchange?.since;
    // Trades by hand are recorded from when guide prices are, and the exchange has records of its own.
    const placesUntil = at => at === undefined ? 0 : Math.min(places, Math.max(0, Math.floor((at - from) / step)));
    const [byHand, there] = [placesUntil(pricesSince), placesUntil(since)];
    const series = [{name: 'Guide price', color: 'var(--ink)', values: guide, unrecorded: 0},
      {name: exchange ? 'Paid by hand' : 'Paid on average in an hour', color: 'var(--hand)', dotted: true,
        unrecorded: byHand, unrecordedText: NOT_RECORDED,
        values: dots(volume, exchange ? paidByHand : paidOnAverage)}];
    if (exchange) {
      series.push(
          {name: 'Buyer came last', color: 'var(--buy)', dotted: true, shape: 'square', unrecorded: there,
            values: dots(exchange.hourly, hour => hour.buyerLast?.price)},
          {name: 'Seller came last', color: 'var(--sell)', dotted: true, shape: 'ring', unrecorded: there,
            values: dots(exchange.hourly, hour => hour.sellerLast?.price)});
    }
    this.#prices.show({
      name: `Price of ${name}`,
      from,
      seconds: step / 1000,
      places,
      series,
      fitted: true,
      fitTimes: true,
      unrecorded: there || byHand,
      unrecordedText: there ? 'Exchange not recorded' : NOT_RECORDED,
      text: value => `${number(value)} gp`,
      // Steps of a few millions in billions need more digits than a single number does.
      scale: value => value < 100_000 ? number(value) : fine.format(value),
    });
    setText(this.find('#item-prices-note'), 'Each mark is the average price paid in an hour.'
        + (exchange ? ' On the exchange it is apart for trades in which the buyer came last and those in which the seller did.' : '')
        + ` Guide prices are known since ${momentOf(pricesSince)}.`);
  }

  #showVolume({time, hours, name, volume, pricesSince}, exchange) {
    const hourly = hoursOf(kindsOf(volume), time, hours, exchange?.since, pricesSince);
    const width = this.find('#item-volume').clientWidth;
    const step = hours === 168 && width > 0 && width / hourly.places < THINNEST_BAR ? 6 : 1;
    const found = step === 1 ? hourly : inStepsOf(hourly, step);
    const {from, places, entries, unrecorded, handUnrecorded} = found;
    const millis = step * HOUR_MILLIS;
    const series = (title, kind) => ({
      name: title,
      color: `var(--${kind})`,
      unrecorded: kind === 'hand' ? handUnrecorded : unrecorded,
      unrecordedText: kind === 'hand' ? NOT_RECORDED : undefined,
      values: valuesOf(found, kind).map((value, place) => from + place * millis > time ? null : value),
      more: place => {
        const trades = entries[place]?.[kind].trades ?? 0;
        return [`in ${number(trades)} ${trades === 1 ? 'trade' : 'trades'}`];
      },
    });
    this.#volume.show({
      name: `Traded quantity of ${name}`,
      from,
      seconds: millis / 1000,
      places,
      // Trades made there count also while the exchange could not be read.
      series: [...exchange || volume.some(hour => hour.exchangeAmount > 0) ? [series('On the exchange', 'exchange')] : [],
        series('By hand', 'hand')],
      bars: true,
      stacked: true,
      unrecorded: unrecorded || handUnrecorded,
      unrecordedText: unrecorded ? 'Exchange not recorded' : NOT_RECORDED,
      fitTimes: true,
      text: number,
      scale: compact,
    });
    setText(this.find('#item-volume-note'), `Each bar is ${step === 1 ? 'an hour' : `${step} hours`}. `
        + 'Only trades with a bot are recorded, and purchases in shops do not count.');
  }
}

/**
 * Says in a word where a price is going. Changes below one percent are none.
 */
export function trendOf(price, before) {
  const change = (price - before) / before;
  return Math.abs(change) < 0.01 ? 'Steady' : change > 0 ? 'Rising' : 'Falling';
}
