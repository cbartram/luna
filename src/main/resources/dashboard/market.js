import {momentOf} from './chart.js';
import {create, setText} from './dom.js';
import {ago, compact, duration, number} from './format.js';
import {OrderBook, beyond} from './book.js';
import {Grid, botColumn} from './grid.js';
import {Change} from './trade.js';

const FOUR_HOURS = 'in 4 hours';

/**
 * How many prices of each side the route lists at most.
 */
const MOST_LEVELS = 200;

/**
 * Whether anything of an item is offered on the exchange, or was traded there in the last 7 days.
 *
 * @param market The answer of the route about the item on the exchange.
 */
export function usedOnExchange({tradeable, buyOffers, sellOffers, trades, lastTrade}) {
  return tradeable && (buyOffers > 0 || sellOffers > 0 || trades > 0 || lastTrade !== undefined);
}

/**
 * What it costs to buy at once above what a sale at once brings, in coins and as a part of the best buy price. Undefined
 * without offers on both sides.
 */
export function gapBetween({bestBuy, bestSell}) {
  if (bestBuy === undefined || bestSell === undefined) {
    return undefined;
  }
  const coins = bestSell - bestBuy;
  return {coins, percent: 100 * coins / bestBuy};
}

/**
 * The offers of one step of the order book, or all of them without a step.
 *
 * @param offers The offers of the route.
 * @param step Its `type` and `price`, or undefined.
 */
export function offersAt(offers, step) {
  return step === undefined ? offers : offers.filter(({type, price}) => type === step.type && price === step.price);
}

/**
 * The step whose offers have to be asked for, because the answer about the item does not list all of them.
 *
 * @param market The answer of the route about the item on the exchange.
 * @param step Its `type` and `price`, or undefined.
 */
export function stepToAsk(market, step) {
  if (step === undefined) {
    return undefined;
  }
  const levels = step.type === 'BUY' ? market.buyLevels : market.sellLevels;
  const level = levels.find(({price}) => price === step.price);
  // A price that is not listed may be further from the best one than the listed prices reach.
  const more = level ? offersAt(market.offers, step).length < level.offers : levels.length >= MOST_LEVELS;
  return more ? step : undefined;
}

/**
 * Numbers the offers of each side from its best one, so that the best of both sides can stand together.
 */
export function ranked(offers) {
  const count = {BUY: 0, SELL: 0};
  return offers.map(offer => ({...offer, rank: count[offer.type]++}));
}

const coins = value => value === undefined ? 'None' : `${number(value)} gp`;

/**
 * The numbers about the exchange as it is now.
 */
const TILES = [
  {title: 'Best buy', read: ({bestBuy}) => coins(bestBuy), note: () => 'Highest price wanted to pay'},
  {title: 'Best sell', read: ({bestSell}) => coins(bestSell), note: () => 'Lowest price asked'},
  {
    title: 'Gap',
    read: market => coins(gapBetween(market)?.coins),
    note: market => {
      const gap = gapBetween(market);
      if (gap === undefined) {
        return 'Needs offers on both sides';
      }
      const percent = `${gap.percent.toFixed(Math.abs(gap.percent) < 10 ? 1 : 0)}% of the best buy.`;
      // Offers cross only while they cannot trade.
      return gap.coins < 0 ? `${percent} Offers whose owners are away are paused, so these do not trade.` : percent;
    },
  },
  {title: 'Wanted', read: ({wanted}) => compact(wanted), exact: ({wanted}) => wanted,
    note: ({buyOffers}) => `in ${number(buyOffers)} buy ${buyOffers === 1 ? 'offer' : 'offers'}`},
  {title: 'On offer', read: ({offered}) => compact(offered), exact: ({offered}) => offered,
    note: ({sellOffers}) => `in ${number(sellOffers)} sell ${sellOffers === 1 ? 'offer' : 'offers'}`},
  {title: 'Last trade', read: ({lastPrice}) => coins(lastPrice),
    note: ({lastTrade, time}) => lastTrade === undefined ? 'In the last 7 days' : ago(time - lastTrade)},
  {title: 'Buy limit', read: ({buyLimit}) => buyLimit === undefined ? 'No limit' : number(buyLimit),
    note: ({buyLimit}) => buyLimit === undefined ? '' : `for each account ${FOUR_HOURS}`},
];

class Tile {

  #value = create('p', {className: 'value'});

  #note = create('p', {className: 'soft'});

  element;

  #tile;

  constructor(tile) {
    this.#tile = tile;
    this.element = create('li', {className: 'panel'}, create('h3', {}, tile.title), this.#value, this.#note);
  }

  update(market) {
    const {read, note, exact} = this.#tile;
    setText(this.#value, read(market));
    this.#value.dataset.hint = exact ? number(exact(market)) : '';
    setText(this.#note, note(market));
  }
}

/**
 * The side of an offer in words, with its color.
 */
class Side {

  element = create('span', {className: 'side'});

  update({type, paused}) {
    this.element.className = `side ${type === 'BUY' ? 'buy' : 'sell'}`;
    setText(this.element, `${type === 'BUY' ? 'Buy' : 'Sell'}${paused ? ', paused' : ''}`);
  }
}

/**
 * How much of an offer has traded. A real player's offer does not say, so it stays empty.
 */
class Progress {

  #bar = create('progress', {max: 1});

  #text = create('span');

  element = create('span', {className: 'filled'}, this.#bar, this.#text);

  update({filled, quantity}) {
    this.element.hidden = filled === undefined;
    if (filled !== undefined) {
      this.#bar.value = filled / quantity;
      setText(this.#text, `${compact(filled)} of ${compact(quantity)}`);
      this.element.dataset.hint = `${number(filled)} of ${number(quantity)} traded`;
    }
  }
}

const player = username => username === undefined ? 'a player' : username;

const offerColumns = [
  {...botColumn('Trader', ({username}) => username, 'a player'), sort: 'trader', named: true,
    value: ({username}) => player(username)},
  {sort: 'side', title: 'Offer', value: ({rank}) => rank, make: () => new Side()},
  {sort: 'price', title: 'Price', number: true, value: ({price}) => price, text: ({price}) => number(price)},
  {sort: 'quantity', title: 'Quantity', number: true, value: ({quantity}) => quantity,
    text: ({quantity}) => compact(quantity), hint: ({quantity}) => number(quantity)},
  {sort: 'progress', title: 'Filled', value: ({filled, quantity}) => filled === undefined ? undefined : filled / quantity,
    make: () => new Progress()},
  {sort: 'guide', title: 'From guide', number: true, value: ({price, guide}) => guide > 0 ? price / guide : undefined,
    make: () => {
      const change = new Change();
      return {element: change.element, update: ({price, guide}) => change.update({price, before: guide > 0 ? guide : undefined})};
    }},
  {sort: 'age', title: 'Age', number: true, value: ({age}) => age,
    text: ({age}) => age === undefined ? '' : duration(age),
    hint: ({placedAt}) => placedAt === undefined ? undefined : `Placed ${momentOf(placedAt)}`},
];

/**
 * The orders of the offers to choose from where the titles of the columns are not shown.
 */
const ORDERS = [
  ['', 'Best of both sides'], ['-side', 'Furthest from the best'], ['-price', 'Price, highest first'],
  ['price', 'Price, lowest first'], ['-quantity', 'Quantity, most first'], ['quantity', 'Quantity, least first'],
  ['-progress', 'Filled, most first'], ['progress', 'Filled, least first'], ['-guide', 'From guide, highest first'],
  ['guide', 'From guide, lowest first'], ['-age', 'Age, oldest first'], ['age', 'Age, newest first'],
  ['trader', 'Trader, A to Z'], ['-trader', 'Trader, Z to A'],
];

const traderColumns = title => [
  {...botColumn(title, ({username}) => username, 'a player'), named: true},
  {title: 'Trades', number: true, text: ({trades}) => number(trades)},
  {title: 'Quantity', number: true, text: ({quantity}) => compact(quantity), hint: ({quantity}) => number(quantity)},
  {title: 'Value', number: true, text: ({value}) => compact(value), hint: ({value}) => `${number(value)} coins`},
];

/**
 * Gives each entry a key that stays while the list around it changes, also where two entries are alike.
 */
export function keyed(entries, keyOf) {
  const seen = new Map();
  return entries.map(entry => {
    const key = keyOf(entry);
    const count = seen.get(key) ?? 0;
    seen.set(key, count + 1);
    return {...entry, key: `${key} ${count}`};
  });
}

/**
 * What the page of an item shows about the Grand Exchange: its numbers now, the order book with its offers, and who trades
 * it the most.
 *
 * @author cbartram
 */
export class ItemMarket {

  #find;

  #tiles = TILES.map(tile => new Tile(tile));

  #book;

  #offers;

  #orders;

  #buyers;

  #sellers;

  /**
   * The step of the order book whose offers are listed, or undefined for all of them.
   */
  #step;

  #market;

  /**
   * @param find Finds an element of the page.
   * @param changed Called when something should be shown again.
   * @param more Called when something has to be asked for.
   */
  constructor(find, changed, more) {
    this.#find = find;
    find('#item-now').append(...this.#tiles.map(({element}) => element));
    this.#book = new OrderBook(find('#item-book'), step => {
      const same = this.#step?.type === step.type && this.#step.price === step.price;
      this.#step = same ? undefined : step;
      changed();
      if (this.#market && stepToAsk(this.#market, this.#step)) {
        more();
      }
      // Where the list is below the book, it may be out of sight.
      if (!same) {
        find('#item-offers-panel').scrollIntoView({block: 'nearest'});
      }
    });
    find('#item-all-offers').addEventListener('click', () => {
      this.#step = undefined;
      changed();
    });
    this.#offers = new Grid(find('#item-offers'), ({key}) => key, offerColumns, 'No open offer.',
        {column: 'side', descending: false, sorted: changed});
    this.#orders = find('#item-offers-sort');
    this.#orders.append(...ORDERS.map(([value, text]) => create('option', {value}, text)));
    this.#orders.addEventListener('change', () => {
      this.#offers.order = this.#orders.value;
      changed();
    });
    this.#buyers = new Grid(find('#item-buyers'), ({username}) => player(username), traderColumns('Buyer'),
        'Nobody has bought it.');
    this.#sellers = new Grid(find('#item-sellers'), ({username}) => player(username), traderColumns('Seller'),
        'Nobody has sold it.');
  }

  /**
   * The step whose offers have to be asked for with an answer, or undefined.
   */
  missing(market) {
    return stepToAsk(market, this.#step);
  }

  /**
   * The order of the offers, as a text for the address.
   */
  get order() {
    return this.#offers.order;
  }

  set order(order) {
    this.#offers.order = order;
  }

  /**
   * Forgets the item before.
   */
  clear() {
    this.#step = undefined;
    this.#market = undefined;
    this.#book.clear();
  }

  /**
   * @param market The answer of the route about the item on the exchange, or undefined while there is none.
   * @param asked The `type`, `price` and `offers` of a step that was asked for, or undefined.
   */
  show(market, asked) {
    this.#market = market;
    const used = market !== undefined && usedOnExchange(market);
    for (const part of ['#item-now', '#item-market', '#item-traders']) {
      this.#find(part).hidden = !used;
    }
    if (!used) {
      return;
    }
    for (const tile of this.#tiles) {
      tile.update(market);
    }
    this.#showBook(market);
    this.#showOffers(market, asked);
    this.#buyers.show(market.buyers);
    this.#sellers.show(market.sellers);
  }

  #showBook({buyLevels, sellLevels, wanted, offered}) {
    this.#book.show(buyLevels, sellLevels, this.#step);
    const [more, less] = [beyond(buyLevels, wanted), beyond(sellLevels, offered)];
    const rest = [more > 0 ? `${number(more)} more are wanted` : '', less > 0 ? `${number(less)} more are on offer` : '']
        .filter(Boolean).join(' and ');
    setText(this.#find('#item-book-note'), `The quantity at each price, the best price first.`
        + (rest === '' ? '' : ` At prices further from the best, ${rest}.`));
  }

  #showOffers(market, asked) {
    const {time, guide, offers, buyOffers, sellOffers, buyLevels, sellLevels} = market;
    const step = this.#step;
    const full = step && asked?.type === step.type && asked.price === step.price ? asked.offers : undefined;
    const entries = full ?? offersAt(offers, step);
    const waiting = full === undefined && stepToAsk(market, step) !== undefined;
    const listed = type => offers.filter(offer => offer.type === type).length;
    let note;
    if (step) {
      const level = (step.type === 'BUY' ? buyLevels : sellLevels).find(({price}) => price === step.price);
      const what = `${step.type === 'BUY' ? 'buy' : 'sell'} offers at ${number(step.price)} gp`;
      note = waiting ? `Asking for the ${what}.`
          : entries.length === 0 ? `There are no ${what} any more.`
              : entries.length < (level?.offers ?? 0)
                  ? `${number(entries.length)} of the ${number(level.offers)} ${what} are listed.`
                  : `Showing the ${what}: ${number(entries.length)}.`;
    } else {
      const cut = [['BUY', buyOffers, 'buy'], ['SELL', sellOffers, 'sell']]
          .filter(([type, all]) => listed(type) < all)
          .map(([type, all, name]) => `the first ${number(listed(type))} of ${number(all)} ${name} offers`);
      note = cut.length === 0 ? `${number(offers.length)} open ${offers.length === 1 ? 'offer' : 'offers'}.`
          : `Listed are ${cut.join(' and ')}, the best of each side first.`;
    }
    setText(this.#find('#item-offers-note'), note);
    // A step without offers has its own line.
    this.#find('#item-offers').hidden = step !== undefined && entries.length === 0;
    this.#find('#item-all-offers').hidden = !step;
    this.#orders.value = this.#offers.order;
    this.#find('#item-players-note').hidden = !entries.some(({username}) => username === undefined);
    this.#offers.show(this.#offers.sorted(keyed(ranked(entries),
        ({type, username, price, placedAt}) => `${type} ${username} ${price} ${placedAt}`)
        .map(offer => ({...offer, guide, age: offer.placedAt === undefined ? undefined : time - offer.placedAt}))));
  }
}
