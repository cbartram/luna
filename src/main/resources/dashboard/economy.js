import {Spark, TimeChart, momentOf} from './chart.js';
import {LiveList, setText} from './dom.js';
import {ExchangeView, latestOf} from './exchange.js';
import {clock, compact, number} from './format.js';
import {Bars, Grid} from './grid.js';
import {InsightPage, ask} from './insight.js';
import {SpanChoice} from './spans.js';
import {Change, Deal, ItemName, Trade} from './trade.js';
import {search} from './words.js';

const REFRESH_SECONDS = 60;

const HOUR_SECONDS = 3600;

const HOUR_MILLIS = HOUR_SECONDS * 1000;

/**
 * How many items a search shows.
 */
const MOST_FOUND = 50;

/**
 * Puts samples that were taken about once an hour into the hours of a chart. An hour with none is null.
 *
 * @param samples The samples, each with its `time`, with the oldest first.
 * @param until The end of the last hour, in epoch milliseconds.
 * @param places How many hours there are.
 * @param valueOf Reads the value of a sample.
 */
export function hourly(samples, until, places, valueOf) {
  const values = Array(places).fill(null);
  for (const sample of samples) {
    const place = places - 1 - Math.floor((until - 1 - sample.time) / HOUR_MILLIS);
    if (place >= 0 && place < places) {
      values[place] = valueOf(sample);
    }
  }
  return values;
}

/**
 * Prices, trades and wealth.
 */
const SOURCES = {
  made: [['drops', 'Monster coin drops'], ['alchemy', 'Alchemy'], ['shop_sales', 'Sales to shops'],
    ['thieving', 'Thieving'], ['starter', 'Starter coins'], ['fees', 'Entrance fees won'],
    ['other', 'Rewards and other']],
  removed: [['shop_purchases', 'Shop purchases'], ['tax', 'Exchange tax'], ['fees', 'Entrance fees'],
    ['ground', 'Lost on the ground'], ['other', 'Fees and other']],
};

export class EconomyPage extends InsightPage {

  #span = new SpanChoice(this.find('#economy-spans'), () => {
    this.#items = undefined;
    this.refresh();
    this.load();
  });

  #risen = this.#movers('#risen', 'No price rose.');

  #fallen = this.#movers('#fallen', 'No price fell.');

  #traded = new Grid(this.find('#traded'), ({id}) => id, [
    {title: 'Item', named: true, make: () => new ItemName()},
    {title: 'Price', number: true, text: ({price}) => price === undefined ? '' : compact(price),
      hint: ({price}) => price === undefined ? undefined : `${number(price)} coins`},
    {title: 'Change', make: () => new Change()},
    {title: 'Trades', number: true, text: ({trades}) => number(trades)},
    {title: 'Quantity', number: true, text: ({amount}) => compact(amount), hint: ({amount}) => number(amount)},
    {title: 'Worth', number: true, text: ({value}) => compact(value), hint: ({value}) => `${number(value)} coins`},
  ], 'No such item was found.');

  #search = this.find('#item-search');

  /**
   * Every item with a price, or undefined until somebody searches.
   */
  #items;

  /**
   * Why the items could not be loaded, or undefined.
   */
  #problem;

  #exchange = new ExchangeView(selector => this.find(selector), () => this.refresh());

  #latest = new LiveList(this.find('#latest-trades'),
      entry => entry.deal ? `${entry.time} ${entry.id} ${entry.seller} ${entry.buyer} ${entry.price}`
          : `${entry.time} ${entry.trader}`,
      entry => entry.deal ? new Deal() : new Trade());

  #coins = new TimeChart(this.find('#coins-chart'));

  #spread = new Bars(this.find('#wealth-bars'));

  constructor(signedOut) {
    super('economy', REFRESH_SECONDS, signedOut);
    this.#search.addEventListener('input', () => {
      this.refresh();
      if (this.#items === undefined) {
        this.#loadItems();
      }
    });
  }

  get route() {
    return `/api/economy?hours=${this.#span.hours}`;
  }

  get state() {
    return {hours: this.#span.asked, search: this.#search.value.trim(), ...this.#exchange.state};
  }

  set state({hours, search = '', find, sort}) {
    this.#exchange.state = {find, sort};
    if (search !== this.#search.value.trim()) {
      this.#search.value = search;
    }
    if (hours !== this.#span.hours) {
      this.#span.hours = hours;
      this.load();
    }
  }

  /**
   * Also asks about the exchange, and for the items again while somebody searches.
   */
  async load() {
    this.#exchange.load(this.#span.hours);
    if (this.#search.value.trim() === '') {
      this.#items = undefined;
    } else {
      this.#loadItems();
    }
    await super.load();
  }

  async #loadItems() {
    const {hours} = this.#span;
    const {answer, problem} = await ask(`/api/economy/items?hours=${hours}`);
    // An answer about another time says nothing about this one.
    if (hours === this.#span.hours) {
      this.#items = answer?.items;
      this.#problem = problem;
      this.refresh();
    }
  }

  /**
   * Shows what is traded the most, or what somebody searches for.
   */
  #showItems(traded) {
    const text = this.#search.value.trim();
    // Without any trade, the note says so and there is no table to say it again.
    this.find('#traded').hidden = text === '' && traded.length === 0;
    if (text === '') {
      this.#traded.show(traded);
      setText(this.find('#items-note'), traded.length === 0 ? 'No bot has traded in this time.'
          : 'The most traded. Click an item for its price over time.');
    } else if (this.#items !== undefined) {
      const found = search(this.#items, text);
      this.#traded.show(found.slice(0, MOST_FOUND));
      setText(this.find('#items-note'), `${number(found.length)} ${found.length === 1 ? 'item' : 'items'} found`
          + `${found.length > MOST_FOUND ? `, of which ${MOST_FOUND} are shown` : ''}.`);
    } else {
      this.#traded.show([]);
      setText(this.find('#items-note'), this.#problem ?? 'Searching.');
    }
  }

  /**
   * Shows the coins of each day, with a column for each day and a row for each source.
   */
  #showFlows(flows) {
    setText(this.find('#flows-note'), flows.length === 0 ? 'Nothing was counted yet.'
        : `By bots, unless a row says players. A day begins at ${clock(flows[0].start)}. Unexplained is how much the `
        + `coins of all bots changed beyond what was counted.`);
    const table = document.createElement('table');
    table.className = 'flows';
    const row = (name, cells, heading = false) => {
      const tr = table.insertRow();
      const th = document.createElement('th');
      th.textContent = name;
      tr.append(th);
      for (const value of cells) {
        const td = document.createElement(heading ? 'th' : 'td');
        if (value !== undefined) {
          td.textContent = heading ? value : compact(value);
          if (!heading) {
            td.title = `${number(value)} coins`;
          }
        }
        tr.append(td);
      }
    };
    const sum = amounts => Object.values(amounts).reduce((total, amount) => total + amount, 0);
    row('', flows.map(({day}) => day.slice(5)), true);
    for (const [side, title] of [['made', 'Made'], ['removed', 'Removed']]) {
      row(title, flows.map(day => sum(day[side])));
      for (const [source, name] of SOURCES[side]) {
        if (flows.some(day => day[side][source] !== undefined)) {
          row(name, flows.map(day => day[side][source] ?? 0));
          table.rows[table.rows.length - 1].className = 'source';
        }
      }
    }
    row('Made by players', flows.map(day => sum(day.playersMade)));
    row('Removed by players', flows.map(day => sum(day.playersRemoved)));
    row('Made minus removed, up to the last count', flows.map(day => day.counted));
    row('Change of all coins of bots', flows.map(day => day.change));
    row('Unexplained', flows.map(day => day.unexplained));
    this.find('#coin-flows').replaceChildren(...flows.length === 0 ? [] : [table]);
  }

  #movers(selector, none) {
    return new Grid(this.find(selector), ({id}) => id, [
      {title: 'Item', named: true, make: () => new ItemName()},
      {title: 'Price', number: true, text: ({price}) => compact(price),
        hint: ({before, price}) => `From ${number(before)} to ${number(price)} coins`},
      {title: 'Change', make: () => new Change()},
      {title: 'Course', make: () => {
        const spark = new Spark();
        return {element: spark.element, update: ({points, before}) => {
          const {time, pricesSince} = this.answer;
          spark.show(points, before, pricesSince, time);
        }};
      }},
    ], none);
  }

  render() {
    const {time, hours: places, pricesSince, risen, fallen, trades, traded, latest, coins, spread} = this.answer;
    setText(this.find('#economy-summary'), `${number(trades)} ${trades === 1 ? 'trade' : 'trades'}`);
    setText(this.find('#prices-since'), pricesSince === undefined ? 'No prices were recorded yet.'
        : `Prices since ${momentOf(pricesSince)}. Items below 20 coins are left out.`);
    this.#risen.show(risen);
    this.#fallen.show(fallen);
    this.#showItems(traded);
    const {market} = this.#exchange;
    this.#latest.show(market === undefined ? latest : latestOf(market.latest, latest), time);
    this.#exchange.render(pricesSince);

    this.#showFlows(this.answer.flows);

    const until = Math.floor(time / HOUR_MILLIS) * HOUR_MILLIS + HOUR_MILLIS;
    this.#coins.show({
      name: 'Coins in the world',
      fitTimes: true,
      from: until - places * HOUR_MILLIS,
      seconds: HOUR_SECONDS,
      places,
      series: [
        {name: 'Everything bots own', color: '#a78bfa', values: hourly(coins, until, places, ({wealth}) => wealth)},
        {name: 'Coins', color: '#2fb59a', values: hourly(coins, until, places, sample => sample.coins)},
      ],
      text: number,
      scale: compact,
    });

    setText(this.find('#wealth-facts'), `All ${number(spread.bots)} bots own ${compact(spread.total)}. The one in the `
        + `middle has ${compact(spread.median)}, and the richest tenth holds ${Math.round(100 * spread.richestShare)}%.`);
    this.#spread.show(spread.bands.map(({from, bots}, index) => {
      const next = spread.bands[index + 1]?.from;
      const range = next === undefined ? `${compact(from)} or more` : `${compact(from)} to ${compact(next)}`;
      return {name: next === undefined ? `${short(from)}+` : short(from), count: bots,
        hint: `Worth ${range}\n${number(bots)} ${bots === 1 ? 'bot' : 'bots'}`};
    }));
  }
}

function short(value) {
  return value >= 1000 && value < 1_000_000 ? `${value / 1000}K` : value >= 1_000_000 ? `${value / 1_000_000}M` : String(value);
}
