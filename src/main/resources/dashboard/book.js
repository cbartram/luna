import {arrange, create, setText} from './dom.js';
import {compact, number} from './format.js';

/**
 * The two sides of the order book, with the class and the words of each.
 */
const SIDES = [{type: 'BUY', name: 'buy', title: 'Buy offers', none: 'Nobody wants to buy it.'},
  {type: 'SELL', name: 'sell', title: 'Sell offers', none: 'Nobody sells it.'}];

/**
 * How much of each side is at prices that are not listed.
 *
 * @param levels The listed prices of a side.
 * @param total The quantity of the whole side.
 */
export function beyond(levels, total) {
  return Math.max(0, total - levels.reduce((sum, level) => sum + level.quantity, 0));
}

/**
 * The open offers by price, the best price of each side at the top. Each price is a button with a bar for its quantity,
 * and the bars of the two sides meet in the middle. Only one button is reached with the tab key, and the arrow keys move
 * between them.
 *
 * @author cbartram
 */
export class OrderBook {

  #frame = create('div', {className: 'book-steps'});

  #sides;

  /**
   * The button that the tab key reaches, by its side and price.
   */
  #current;

  /**
   * @param parent The element for the book.
   * @param chosen Called with the `type` and `price` of a step that somebody clicked.
   */
  constructor(parent, chosen) {
    this.#sides = SIDES.map(side => ({
      ...side,
      list: create('ol', {className: `book-side ${side.name}`, ariaLabel: side.title}),
      empty: create('p', {className: 'soft', hidden: true}, side.none),
      rows: new Map(),
    }));
    this.#frame.append(...this.#sides.map(({list, empty}) => create('div', {}, list, empty)));
    parent.append(create('div', {className: 'book-titles', ariaHidden: 'true'},
        ...SIDES.map(({name, title}) => create('span', {className: `side ${name}`}, title))), this.#frame);
    this.#frame.addEventListener('click', event => {
      const button = event.target.closest('button');
      if (button) {
        this.#current = button.dataset.step;
        this.#rove();
        chosen({type: button.dataset.type, price: Number(button.dataset.price)});
      }
    });
    this.#frame.addEventListener('keydown', event => this.#move(event));
    this.#frame.addEventListener('focusin', ({target}) => {
      if (target.dataset.step) {
        this.#current = target.dataset.step;
        this.#rove();
      }
    });
  }

  /**
   * Forgets the offers of the item before.
   */
  clear() {
    this.#current = undefined;
    for (const side of this.#sides) {
      side.rows.clear();
      side.list.replaceChildren();
    }
    this.#frame.scrollTop = 0;
  }

  /**
   * @param buy The prices of the buy offers, the best first, each with its `quantity` and number of `offers`.
   * @param sell Those of the sell offers.
   * @param chosen The `type` and `price` of the step whose offers are listed, or undefined.
   */
  show(buy, sell, chosen) {
    const most = Math.max(1, ...[...buy, ...sell].map(({quantity}) => quantity));
    this.#sides.forEach((side, index) => {
      const levels = [buy, sell][index];
      const focused = [...side.list.children].findIndex(item => item.firstChild === document.activeElement);
      const rows = new Map();
      for (const {price, quantity, offers} of levels) {
        const row = side.rows.get(price) ?? this.#make(side, price);
        setText(row.quantity, compact(quantity));
        row.bar.style.width = `${100 * quantity / most}%`;
        const words = `${number(quantity)} in ${number(offers)} ${offers === 1 ? 'offer' : 'offers'}`;
        row.button.ariaLabel = `${side.name === 'buy' ? 'Buy' : 'Sell'} at ${number(price)} coins: ${words}`;
        row.button.dataset.hint = `${words} to ${side.name} at ${number(price)} coins. Click to list them.`;
        row.button.ariaPressed = String(chosen?.type === side.type && chosen.price === price);
        rows.set(price, row);
      }
      side.rows = rows;
      arrange(side.list, [...rows.values()].map(row => row.element));
      side.empty.hidden = levels.length > 0;
      // A price that is gone leaves the keyboard at the one that took its place.
      if (focused >= 0 && !this.#frame.contains(document.activeElement)) {
        side.list.children[Math.min(focused, side.list.children.length - 1)]?.firstChild.focus({preventScroll: true});
      }
    });
    this.#rove();
  }

  #make({type, name}, price) {
    const quantity = create('span', {className: 'quantity'});
    const bar = create('span', {className: 'bar'});
    const button = create('button', {type: 'button', className: 'plain step'},
        create('span', {className: 'price'}, number(price)), create('span', {className: 'room'}, bar, quantity));
    Object.assign(button.dataset, {step: `${name} ${price}`, type, price: String(price)});
    return {element: create('li', {}, button), button, quantity, bar};
  }

  #buttons(side) {
    return [...side.list.children].map(item => item.firstChild);
  }

  /**
   * Leaves one button in the order of the tab key: the last one used, or else the best price.
   */
  #rove() {
    const all = this.#sides.flatMap(side => this.#buttons(side));
    const current = all.find(button => button.dataset.step === this.#current) ?? all[0];
    for (const button of all) {
      button.tabIndex = button === current ? 0 : -1;
    }
  }

  #move(event) {
    const lists = this.#sides.map(side => this.#buttons(side));
    const side = lists.findIndex(buttons => buttons.includes(event.target));
    if (side < 0) {
      return;
    }
    const place = lists[side].indexOf(event.target);
    const other = lists[1 - side];
    const next = {
      ArrowUp: lists[side][place - 1],
      ArrowDown: lists[side][place + 1],
      ArrowLeft: side === 1 ? other[Math.min(place, other.length - 1)] : undefined,
      ArrowRight: side === 0 ? other[Math.min(place, other.length - 1)] : undefined,
      Home: lists[side][0],
      End: lists[side].at(-1),
    };
    if (event.key in next) {
      event.preventDefault();
      next[event.key]?.focus();
    }
  }
}
