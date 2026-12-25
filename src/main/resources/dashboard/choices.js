import {create, setText} from './dom.js';

/**
 * A row of buttons of which one is chosen.
 */
export class Choices {

  #buttons = new Map();

  /**
   * @param parent The element for the buttons.
   * @param choices What to choose from. Each has a `name` and a `title`, and one with a `band` has a dot in the
   *     color of that rarity.
   * @param chosen Called with the name of the button that was clicked.
   */
  constructor(parent, choices, chosen) {
    for (const {name, title, band} of choices) {
      const count = create('span', {className: 'number', hidden: true});
      const button = create('button', {type: 'button'}, create('span', {className: 'name'}, title), count);
      if (band) {
        button.dataset.band = band;
      }
      button.addEventListener('click', () => chosen(name));
      this.#buttons.set(name, {button, count});
      parent.append(button);
    }
  }

  /**
   * @param chosen The name of the chosen button.
   * @param counts How many bots each button stands for, by its name, or undefined to show no numbers.
   */
  show(chosen, counts) {
    for (const [name, {button, count}] of this.#buttons) {
      button.ariaPressed = name === chosen;
      count.hidden = counts === undefined;
      if (counts) {
        setText(count, String(counts.get(name) ?? 0));
      }
    }
  }

  hide(name, hidden) {
    this.#buttons.get(name).button.hidden = hidden;
  }
}
