import {momentOf} from './chart.js';
import {LiveList, create, keepPlace, setText} from './dom.js';
import {compact, duration, number} from './format.js';
import {Grid} from './grid.js';
import {loadIcons} from './icons.js';
import {ask} from './insight.js';
import {Progress, Side, keyed} from './market.js';
import {GuideChange, ItemName} from './trade.js';

const DAYS = 7;

const HOURS = DAYS * 24;

const COINS = 995;

/**
 * How many slots the game gives everybody.
 */
const SLOTS = 8;

/**
 * How long to wait before asking again.
 */
const REFRESH_MILLIS = 60_000;

/**
 * The slots in the order of the game, each with its number from 1 and its offer if it has one.
 *
 * @param offers The offers of the route, whose slots count from 0.
 */
export function slotsOf(offers) {
  const length = Math.max(SLOTS, ...offers.map(({slot}) => slot + 1));
  return Array.from({length}, (_, slot) => ({number: slot + 1, offer: offers.find(offer => offer.slot === slot)}));
}

/**
 * What waits to be collected in all slots together: each item once with its amount, and the coins last.
 */
export function waitingOf(offers) {
  const items = new Map();
  let coins = 0;
  for (const {id, name, readyItems, readyCoins} of offers) {
    coins += readyCoins;
    if (readyItems > 0) {
      // Coins are never an item of an offer, so they cannot be counted twice.
      items.set(id, {id, name, amount: (items.get(id)?.amount ?? 0) + readyItems});
    }
  }
  return [...items.values(), ...coins > 0 ? [{id: COINS, name: 'Coins', amount: coins}] : []];
}

/**
 * From when on the records of an answer are complete, if that is later than the start of its time, and otherwise
 * undefined. Older records can be listed all the same.
 */
export function lateSince({time, hours, since}) {
  // The records of a whole time begin within a minute of its start.
  return since !== undefined && since > time - hours * 3_600_000 + 60_000 ? since : undefined;
}

/**
 * How many of the sold ones of an item the profit is about, in words, or an empty text where it is about all or none.
 */
export function countedOf({resold, sold}) {
  return resold > 0 && resold < sold ? `${number(resold)} of ${number(sold)} sold count` : '';
}

/**
 * Says what the profit means, or why there is none to show.
 *
 * @param answer The answer of the route about the bot.
 * @returns {{shown: boolean, text: string}} `shown` if something was bought and sold again.
 */
export function profitOf({items, tax}) {
  const sum = key => items.reduce((total, item) => total + item[key], 0);
  const [resold, sold] = [sum('resold'), sum('sold')];
  if (sold === 0) {
    return {shown: false, text: 'It has sold nothing yet, so there is no profit.'};
  }
  if (resold === 0) {
    return {shown: false, text: `Nothing that it sold in the last ${DAYS} days is known to have been bought on the `
        + 'exchange before, so there is no profit.'};
  }
  const what = resold === 1 ? 'the 1 item that it bought and sold again'
      : `the ${number(resold)} items that it bought and sold again`;
  const rest = resold < sold ? ` ${number(resold)} of ${number(sold)} sold count, as no purchase is known for the rest.`
      : '';
  return {shown: true, text: `Profit is what ${what} brought${tax > 0 ? ' after tax' : ''}, less what it paid for `
      + `them on the exchange, the oldest purchase first.${rest} It counts sales in the last ${DAYS} days and knows no `
      + 'purchase older than that.'};
}

/**
 * What to say above the offers: that the exchange is off or unused, and what becomes of the offers of an offline bot.
 *
 * @param answer The answer of the route about the bot.
 * @param online If the bot is online.
 * @returns {string[]} The lines, of which there may be none.
 */
export function linesOf({enabled, used, offers}, online) {
  if (!used) {
    return [enabled ? `This bot has not used the Grand Exchange in the last ${DAYS} days.` : 'The Grand Exchange is off.'];
  }
  const lines = enabled ? [] : ['The Grand Exchange is off. No new offers can be placed.'];
  const open = offers.filter(({state}) => state === 'OPEN');
  if (!online && open.length > 0) {
    lines.push(open.some(({paused}) => paused)
        ? 'This bot is offline. Its offers are paused because it has been away for too long, until it is back.'
        : 'This bot is offline. Its offers go on without it.');
  }
  return lines;
}

const signed = value => `${value > 0 ? '+' : value < 0 ? '\u2212' : ''}${compact(Math.abs(value))}`;

/**
 * One of the slots, drawn as a box like those of the game.
 */
class Slot {

  #title = create('span', {className: 'slot-number'});

  #side = new Side();

  #state = create('span', {className: 'slot-state'});

  #item = new ItemName();

  #progress = new Progress();

  #price = create('span');

  #guide = new GuideChange();

  #age = create('p', {className: 'soft'});

  #ready = create('p', {className: 'ready'});

  #empty = create('p', {className: 'soft'}, 'Empty');

  #offer = create('div', {className: 'slot-offer'}, this.#item.element, this.#progress.element,
      create('p', {}, this.#price, ' ', this.#guide.element), this.#age, this.#ready);

  element = create('li', {},
      create('p', {className: 'slot-head'}, this.#title, this.#side.element, this.#state), this.#offer, this.#empty);

  update({number: slot, offer}, time) {
    setText(this.#title, `Slot ${slot}`);
    this.#side.element.hidden = offer === undefined;
    this.#offer.hidden = offer === undefined;
    this.#empty.hidden = offer !== undefined;
    const {state, type, id, name, quantity, filled, price, guide, placedAt, paused, readyItems, readyCoins, tax} =
        offer ?? {};
    this.element.className = offer === undefined ? 'free' : `${state.toLowerCase()}${paused ? ' paused' : ''}`;
    setText(this.#state, state === 'FINISHED' ? 'Finished' : state === 'ABORTED' ? 'Aborted' : '');
    if (offer === undefined) {
      return;
    }
    this.#side.update({type, paused});
    this.#item.update({id, name});
    this.#progress.update({filled, quantity});
    setText(this.#price, `${number(price)} gp each`);
    this.#guide.update({price, guide});
    setText(this.#age, `Placed ${duration(time - placedAt)} ago${tax > 0 ? `, ${compact(tax)} tax` : ''}`);
    this.#age.dataset.hint = `Placed ${momentOf(placedAt)}${tax > 0 ? `, ${number(tax)} coins of tax` : ''}`;
    const ready = [readyItems > 0 ? `${compact(readyItems)} ${readyItems === 1 ? 'item' : 'items'}` : '',
      readyCoins > 0 ? `${compact(readyCoins)} coins` : ''].filter(Boolean).join(' and ');
    this.#ready.hidden = ready === '';
    setText(this.#ready, `To collect: ${ready}`);
    this.#ready.dataset.hint = `${number(readyItems)} items and ${number(readyCoins)} coins`;
  }
}

/**
 * Makes a column with items and their icons.
 */
const itemColumn = {sort: 'item', title: 'Item', named: true, value: ({name}) => name, make: () => new ItemName()};

/**
 * Makes a column of numbers that are written short, with the whole number on top of them.
 */
const amountColumn = (sort, title, read, write = compact) => ({
  sort, title, number: true, mark: sort, value: read,
  text: entry => read(entry) === undefined ? '' : write(read(entry)),
  hint: entry => read(entry) === undefined ? undefined : number(read(entry)),
});

const resultColumns = [
  itemColumn,
  amountColumn('bought', 'Bought', ({bought}) => bought),
  amountColumn('spent', 'Spent', ({spent}) => spent),
  amountColumn('sold', 'Sold', ({sold}) => sold),
  amountColumn('earned', 'Earned', ({earned}) => earned),
  {sort: 'profit', title: 'Profit', number: true, mark: 'profit',
    value: ({resold, profit}) => resold > 0 ? profit : undefined,
    make: () => {
      const value = create('span', {className: 'profit-value'});
      const counted = create('span', {className: 'profit-counted'});
      return {
        element: create('span', {}, value, counted),
        update(item) {
          setText(value, item.resold > 0 ? signed(item.profit) : '');
          value.dataset.hint = item.resold > 0 ? `${number(item.profit)} coins` : '';
          setText(counted, countedOf(item));
        },
      };
    }},
];

const finishedColumns = [
  itemColumn,
  {sort: 'side', title: 'Offer', mark: 'side-cell', value: ({type, reason}) => `${type} ${reason}`, make: () => {
    const side = new Side();
    const aborted = create('span', {className: 'soft'}, ', aborted');
    return {
      element: create('span', {}, side.element, aborted),
      update({type, reason}) {
        side.update({type});
        aborted.hidden = reason !== 'aborted';
      },
    };
  }},
  {sort: 'quantity', title: 'Quantity', number: true, mark: 'quantity', value: ({filled}) => filled,
    text: ({filled, quantity}) => `${compact(filled)} of ${compact(quantity)}`,
    hint: ({filled, quantity}) => `${number(filled)} of ${number(quantity)} traded`},
  amountColumn('price', 'Offer price', ({price}) => price, number),
  {...amountColumn('coins', 'Coins', ({coins}) => coins),
    hint: ({type, coins}) => `${number(coins)} coins ${type === 'BUY' ? 'paid' : 'received'}`},
  amountColumn('tax', 'Tax', ({tax}) => tax),
  {sort: 'took', title: 'Took', number: true, mark: 'took', value: ({placedAt, endedAt}) => endedAt - placedAt,
    text: ({placedAt, endedAt}) => endedAt - placedAt < 1000 ? 'under 1 s' : duration(endedAt - placedAt)},
  {sort: 'ended', title: 'Ended', number: true, mark: 'ended', value: ({endedAt}) => endedAt,
    text: ({age}) => `${duration(age)} ago`, hint: ({endedAt}) => `Ended ${momentOf(endedAt)}`},
];

/**
 * The orders to choose from where the titles of the columns are not shown.
 */
const RESULT_ORDERS = [
  ['', 'Profit, highest first'], ['profit', 'Profit, lowest first'], ['-spent', 'Spent, most first'],
  ['-earned', 'Earned, most first'], ['item', 'Item, A to Z'],
];

const FINISHED_ORDERS = [
  ['', 'Newest first'], ['ended', 'Oldest first'], ['-coins', 'Coins, most first'], ['-quantity', 'Quantity, most first'],
  ['-took', 'Longest first'], ['item', 'Item, A to Z'], ['side', 'Buys first'],
];

/**
 * A sortable table with a list of its orders for narrow windows.
 */
class Table {

  #grid;

  #select;

  #entries = [];

  constructor(parent, select, columns, orders, column, keyOf) {
    this.#select = select;
    this.#grid = new Grid(parent, keyOf, columns, 'None.', {column, descending: true, sorted: () => this.#draw()});
    select.append(...orders.map(([value, text]) => create('option', {value}, text)));
    select.addEventListener('change', () => {
      this.#grid.order = select.value;
      this.#draw();
    });
  }

  show(entries) {
    this.#entries = entries;
    this.#draw();
  }

  #draw() {
    this.#select.value = this.#grid.order;
    this.#select.parentElement.hidden = this.#entries.length === 0;
    keepPlace(() => this.#grid.show(this.#grid.sorted(this.#entries)));
  }
}

/**
 * What the page of a bot shows about the Grand Exchange: its slots, what waits to be collected, what it earned and spent,
 * its finished offers and the buy limits that it used up. It asks its own route once a minute, so the live stream of the
 * page does not carry any of it.
 *
 * @author cbartram
 */
export class TraderPanel {

  #find;

  #username;

  #signedOut;

  #slots;

  #waiting;

  #results;

  #finished;

  #limits;

  #answer;

  #problem;

  #online = true;

  #timer;

  #closed = false;

  /**
   * @param elements A copy of the page's template.
   * @param username The bot's exact username.
   * @param signedOut Called when the session has ended.
   */
  constructor(elements, username, signedOut) {
    const find = id => elements.getElementById(id);
    this.#username = username;
    this.#signedOut = signedOut;
    this.#find = {
      panel: find('bot-exchange'), lines: find('bot-exchange-lines'), body: find('bot-exchange-body'),
      collect: find('bot-collect-part'), taxTile: find('bot-tax'), profitTile: find('bot-profit'),
      earned: find('bot-earned'), spent: find('bot-spent'), tax: find('bot-tax-value'),
      profit: find('bot-profit-value'), profitNote: find('bot-profit-note'), results: find('bot-results-part'),
      finishedNote: find('bot-finished-note'), finishedPart: find('bot-finished'), limits: find('bot-limits-part'),
      since: find('bot-since'),
    };
    this.#slots = new LiveList(find('bot-slots'), ({number: slot}) => slot, () => new Slot());
    this.#waiting = new LiveList(find('bot-collect'), ({id}) => id, () => {
      const item = new ItemName();
      const amount = create('span');
      return {
        element: create('li', {}, amount, item.element),
        update(entry) {
          item.update(entry);
          setText(amount, compact(entry.amount));
          amount.dataset.hint = number(entry.amount);
        },
      };
    });
    this.#results = new Table(find('bot-results'), find('bot-results-sort'), resultColumns, RESULT_ORDERS, 'profit',
        ({id}) => id);
    this.#finished = new Table(find('bot-finished'), find('bot-finished-sort'), finishedColumns, FINISHED_ORDERS,
        'ended', ({key}) => key);
    this.#limits = new LiveList(find('bot-limits'), ({id}) => id, () => {
      const item = new ItemName();
      const text = create('span', {className: 'soft'});
      return {
        element: create('li', {}, item.element, text),
        update({id, name, limit, bought, resetsAt}, time) {
          item.update({id, name});
          setText(text, `${number(bought)} of ${number(limit)} bought. Back in ${duration(resetsAt - time)}.`);
          text.dataset.hint = `Back ${momentOf(resetsAt)}`;
        },
      };
    });
  }

  open() {
    this.#load();
  }

  close() {
    this.#closed = true;
    clearTimeout(this.#timer);
  }

  show({savedAt}) {
    this.#setOnline(savedAt === undefined);
  }

  loggedOut() {
    this.#setOnline(false);
  }

  #setOnline(online) {
    if (online !== this.#online) {
      this.#online = online;
      this.#render();
    }
  }

  /**
   * Asks the server now, and again later. The next question waits for this answer, so none can pass another.
   */
  async #load() {
    const address = `/api/exchange/bots/${encodeURIComponent(this.#username)}?hours=${HOURS}`;
    const [{answer, problem, status, signedOut}] = await Promise.all([ask(address), loadIcons()]);
    // The page may show another bot by now.
    if (this.#closed) {
      return;
    }
    if (signedOut) {
      this.#signedOut();
      return;
    }
    // There is no such bot, which the page says itself.
    if (status === 404) {
      this.#answer = undefined;
      this.#problem = undefined;
    } else {
      this.#answer = answer ?? this.#answer;
      this.#problem = problem;
    }
    this.#render();
    this.#timer = setTimeout(() => this.#load(), REFRESH_MILLIS);
  }

  #render() {
    const answer = this.#answer;
    const find = this.#find;
    const lines = [
      // What was read before stays, so it says from when it is.
      ...this.#problem ? [`The exchange could not be read. ${this.#problem}`
          + (answer ? ` What is shown is from ${momentOf(answer.time)}.` : '')] : [],
      ...answer ? linesOf(answer, this.#online) : [],
    ];
    find.panel.hidden = lines.length === 0 && !answer;
    find.lines.replaceChildren(...lines.map(line => create('p', {className: 'soft'}, line)));
    find.body.hidden = !answer?.used;
    if (!answer?.used) {
      return;
    }
    const {time, taxOn, offers, finished, moreFinished, earned, spent, tax, profit, items, limits} = answer;
    keepPlace(() => {
      this.#slots.show(slotsOf(offers), time);
      const waiting = waitingOf(offers);
      find.collect.hidden = waiting.length === 0;
      this.#waiting.show(waiting);
      find.limits.hidden = limits.length === 0;
      this.#limits.show(limits, time);
    });
    for (const [element, value] of [[find.earned, earned], [find.spent, spent], [find.tax, tax]]) {
      setText(element, `${compact(value)} gp`);
      element.dataset.hint = `${number(value)} coins`;
    }
    find.taxTile.hidden = !taxOn && tax === 0;
    const since = lateSince(answer);
    find.since.hidden = since === undefined;
    setText(find.since, since === undefined ? '' : `The records are complete only from ${momentOf(since)}.`);
    const {shown, text} = profitOf(answer);
    find.profitTile.hidden = !shown;
    setText(find.profit, `${signed(profit)} gp`);
    find.profit.dataset.hint = `${number(profit)} coins`;
    find.profit.className = `value${profit > 0 ? ' gain' : profit < 0 ? ' loss' : ''}`;
    setText(find.profitNote, text);
    find.results.hidden = items.length === 0;
    this.#results.show(items);
    find.finishedPart.closest('section').classList.toggle('untaxed', !taxOn && finished.every(offer => offer.tax === 0));
    setText(find.finishedNote, moreFinished
        ? `Only the newest ${number(finished.length)} are listed. The numbers of the result count all recorded trades.`
        : finished.length === 0 ? `No offer has ended in the last ${DAYS} days.`
            : `${number(finished.length)} ${finished.length === 1 ? 'offer has' : 'offers have'} ended in the last `
                + `${DAYS} days.`);
    find.finishedPart.hidden = finished.length === 0;
    this.#finished.show(keyed(finished, ({endedAt, id, type, placedAt}) => `${endedAt} ${id} ${type} ${placedAt}`)
        .map(offer => ({...offer, age: time - offer.endedAt})));
  }
}
