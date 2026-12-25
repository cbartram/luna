import {addressOfItem} from './address.js';
import {addressOf, create, setText} from './dom.js';
import {ago, compact, number} from './format.js';
import {ItemIcon} from './icons.js';

const COINS = 995;

/**
 * An item with its icon, which leads to its own page.
 *
 * @author cbartram
 */
export class ItemName {

  #icon = new ItemIcon();

  #name = create('a');

  element = create('span', {className: 'item-name'}, this.#icon.element, this.#name);

  update({id, name, amount = 1}) {
    this.#icon.show({id, amount});
    setText(this.#name, name);
    this.#name.href = addressOfItem(id);
  }
}

/**
 * Writes by how much a price or a number changed: +12%, or ×3.4 once it is more than twice as high.
 */
export function changeOf(before, price) {
  if (price > 2 * before) {
    return `\u00d7${(price / before).toFixed(1)}`;
  }
  const change = 100 * (price - before) / before;
  const text = Math.abs(change) < 10 ? Math.abs(change).toFixed(1) : String(Math.round(Math.abs(change)));
  return `${change < 0 ? '\u2212' : '+'}${text}%`;
}

/**
 * By how much a price changed, with an arrow in the direction it went.
 */
export class Change {

  element = create('span', {className: 'change'});

  /**
   * @param entry Its `price` now and what it was `before`. Without one of them there is nothing to show.
   */
  update({price, before}) {
    const known = price !== undefined && before !== undefined;
    const way = !known || price === before ? 'same' : price > before ? 'up' : 'down';
    this.element.className = `change ${way}`;
    setText(this.element, !known ? '' : way === 'same' ? '0%' : changeOf(before, price));
  }
}

/**
 * By how much a price is above or below the guide price: +12% from guide, or ×3.4 the guide price once it is more
 * than twice as high.
 */
export class GuideChange {

  #change = new Change();

  #words = create('span', {className: 'soft'});

  element = create('span', {className: 'against-guide'}, this.#change.element, ' ', this.#words);

  /**
   * @param entry Its `price` and its `guide` price. Without a guide price there is nothing to show.
   */
  update({price, guide}) {
    this.element.hidden = !(guide > 0);
    this.#change.update({price, before: guide > 0 ? guide : undefined});
    setText(this.#words, price > 2 * guide ? 'the guide price' : 'from guide');
    this.element.dataset.hint = guide > 0 ? `The guide price is ${number(guide)} gp` : '';
  }
}

/**
 * Marks something as traded on the Grand Exchange or by hand, in the color that each has all over the page.
 *
 * @param exchange Whether it is the exchange.
 * @param text What to write beside the color.
 */
export function kindMark(exchange, text = exchange ? 'Exchange' : 'By hand') {
  return create('span', {className: `kind ${exchange ? 'exchange' : 'hand'}`}, text);
}

/**
 * One trade: who gave what to whom. A trade that says whether it was made on the Grand Exchange is marked with that.
 */
export class Trade {

  #time = create('span', {className: 'time'});

  #text = create('span', {className: 'text'});

  element = create('li', {}, this.#time, this.#text);

  #filled = false;

  update({time, trader, partner, gave, got, exchange}, now) {
    setText(this.#time, ago(now - time));
    if (!this.#filled) {
      this.#filled = true;
      this.#text.append(...exchange === undefined ? [] : [kindMark(exchange), ' '], botLink(trader), ' gave ',
          ...listOf(gave), ' to ', botLink(partner), ' for ', ...listOf(got));
    }
  }
}

/**
 * One trade of the Grand Exchange: who sold how many of what to whom, and for how much.
 */
export class Deal {

  #time = create('span', {className: 'time'});

  #text = create('span', {className: 'text'});

  element = create('li', {}, this.#time, this.#text);

  #filled = false;

  update({time, id, name, quantity, price, value, tax, seller, buyer}, now) {
    setText(this.#time, ago(now - time));
    if (!this.#filled) {
      this.#filled = true;
      this.#text.append(kindMark(true), ' ', botLink(seller, 'A player'), ' sold ', `${compact(quantity)} `,
          create('a', {href: addressOfItem(id)}, name), ' to ', botLink(buyer), ` for ${compact(value)} coins`,
          ...quantity === 1 ? [] : [` (${compact(price)} each)`],
          ...tax > 0 ? [`, ${compact(tax)} tax`] : []);
      this.element.dataset.hint = `${number(quantity)} \u00d7 ${number(price)} = ${number(value)} coins`
          + `${tax > 0 ? `, of which ${number(tax)} were removed as tax` : ''}`;
    }
  }
}

/**
 * A link to a bot. Real players have no name here and no page.
 */
function botLink(username, player = 'a player') {
  return username === undefined ? player : create('a', {href: addressOf(username)}, username);
}

/**
 * Names the items of one side of a trade. All but coins are links.
 */
function listOf(items) {
  return items.length === 0 ? ['nothing'] : items.flatMap(({id, name, amount}, index) => [
    index > 0 ? ', ' : '', amount === 1 ? '' : `${compact(amount)} `,
    id === COINS ? name : create('a', {href: addressOfItem(id)}, name)]);
}
