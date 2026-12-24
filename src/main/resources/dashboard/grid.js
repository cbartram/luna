import {addressOf, arrange, compareText, create, setText} from './dom.js';

/**
 * A plain table. A row keeps its elements while its key is there.
 */
export class Grid {

  #body = create('tbody', {role: 'rowgroup'});

  #keyOf;

  #columns;

  #none;

  #rows = new Map();

  #headers;

  #sorting;

  /**
   * The column that it is sorted by and whether the order is turned around.
   */
  #sortedBy;

  #descending;

  /**
   * @param parent The element for the table.
   * @param keyOf Reads what tells an entry apart from the others.
   * @param columns The columns from left to right. Each has a `title` and either a `text`, which writes the entry, or a
   *     `make`, which makes something with an `element` and a method `update(entry)`. `number` puts it on the right,
   *     `wide` lets its text take more than one line, `mark` is a further class of its cells, and `hint` says more about the entry. A column with a `sort` name
   *     and a `value` can be sorted by, and `named` marks the column that names the entry.
   * @param none What to say while there are no entries.
   * @param sorting Makes the titles buttons. Its `column` and `descending` are the order before somebody chooses one,
   *     and `sorted` is called after somebody did.
   */
  constructor(parent, keyOf, columns, none, sorting) {
    this.#keyOf = keyOf;
    this.#columns = columns;
    this.#none = create('p', {className: 'soft', hidden: true}, none);
    this.#sorting = sorting;
    this.#headers = columns.map((column, index) => {
      let title = column.title;
      if (sorting && column.sort) {
        title = create('button', {type: 'button'}, column.title);
        title.addEventListener('click', () => {
          this.#sortBy(column);
          sorting.sorted();
        });
      }
      const header = create('th', {scope: 'col', className: classOf(column), role: 'columnheader',
        ariaColIndex: String(index + 1)}, title);
      header.dataset.title = column.title;
      return header;
    });
    const head = create('tr', {role: 'row'}, ...this.#headers);
    this.order = '';
    parent.append(create('div', {className: 'grid-frame'},
        create('table', {className: 'grid', role: 'table'}, create('thead', {role: 'rowgroup'}, head), this.#body)),
        this.#none);
  }

  /**
   * The name of the column that it is sorted by, after a minus if the order is turned around. It is empty for the order
   * that it begins with.
   */
  get order() {
    const {column, descending} = this.#sorting ?? {};
    return this.#sortedBy === undefined || this.#sortedBy.sort === column && this.#descending === descending ? ''
        : (this.#descending ? '-' : '') + this.#sortedBy.sort;
  }

  set order(order) {
    if (!this.#sorting) {
      return;
    }
    const chosen = this.#columns.find(column => column.sort === order.replace(/^-/, ''));
    this.#sortedBy = chosen ?? this.#columns.find(column => column.sort === this.#sorting.column);
    this.#descending = chosen ? order.startsWith('-') : this.#sorting.descending;
    this.#showOrder();
  }

  /**
   * Puts entries into the chosen order.
   */
  sorted(entries) {
    return sortedBy(entries, this.#sortedBy.value, this.#descending);
  }

  /**
   * Sorts by a column, or turns the order around if it is the chosen one. Numbers begin with the largest.
   */
  #sortBy(column) {
    this.#descending = column === this.#sortedBy ? !this.#descending : column.number === true;
    this.#sortedBy = column;
    this.#showOrder();
  }

  #showOrder() {
    this.#columns.forEach((column, index) => {
      if (column.sort) {
        this.#headers[index].ariaSort = column !== this.#sortedBy ? 'none'
            : this.#descending ? 'descending' : 'ascending';
      }
    });
  }

  show(entries) {
    const rows = new Map();
    entries.forEach((entry, index) => {
      const key = String(this.#keyOf(entry, index));
      const row = this.#rows.get(key) ?? this.#make();
      row.update(entry);
      rows.set(key, row);
    });
    this.#rows = rows;
    arrange(this.#body, [...rows.values()].map(row => row.element));
    this.#none.hidden = entries.length > 0;
    this.#body.closest('.grid-frame').hidden = entries.length === 0;
  }

  #make() {
    const cells = this.#columns.map((column, index) => {
      // The place of a cell stays known where others of its row are not shown.
      const cell = create('td', {className: classOf(column), role: 'cell', ariaColIndex: String(index + 1)});
      const part = column.make?.();
      if (part) {
        cell.append(part.element);
      }
      return {column, cell, part};
    });
    return {
      element: create('tr', {role: 'row'}, ...cells.map(({cell}) => cell)),
      update(entry) {
        for (const {column: {text, hint}, cell, part} of cells) {
          if (part) {
            part.update(entry);
          } else {
            setText(cell, text(entry) ?? '');
          }
          if (hint) {
            cell.dataset.hint = hint(entry) ?? '';
          }
        }
      },
    };
  }
}

/**
 * Sorts entries by a value, which is a text or a number. Entries without one come last in both directions, and equal
 * ones keep their order.
 */
export function sortedBy(entries, value, descending) {
  return [...entries].sort((a, b) => {
    const left = value(a);
    const right = value(b);
    let order = (left === undefined) - (right === undefined);
    if (order === 0 && left !== undefined) {
      order = typeof left === 'number' ? left - right : compareText(left, right);
      order = descending ? -order : order;
    }
    return order;
  });
}

function classOf({number, wide, named, mark}) {
  return [number && 'number', wide && 'wide', named && 'named', mark].filter(Boolean).join(' ');
}

/**
 * Makes a column with links to bots.
 *
 * @param title The title of the column.
 * @param nameOf Reads the username, or undefined for somebody without a page.
 * @param otherwise What to write for those.
 */
export function botColumn(title, nameOf, otherwise = '') {
  return {title, make: () => {
    const element = create('span');
    const link = create('a');
    return {
      element,
      update(entry) {
        const name = nameOf(entry);
        if (name === undefined) {
          setText(element, otherwise);
          return;
        }
        setText(link, name);
        link.href = addressOf(name);
        if (link.parentElement !== element) {
          element.replaceChildren(link);
        }
      },
    };
  }};
}

/**
 * Shows how many there are of each kind as bars that stand side by side, each with its number and what it stands for.
 */
export class Bars {

  #parent;

  #bars = [];

  constructor(parent) {
    this.#parent = parent;
    parent.classList.add('bars');
  }

  /**
   * @param bars What to show, always the same number of bars. Each has a `name`, a `count` and a `hint`.
   */
  show(bars) {
    while (this.#bars.length < bars.length) {
      const count = create('span', {className: 'count'});
      const bar = create('span', {className: 'bar'});
      const name = create('span', {className: 'name'});
      const element = create('li', {tabIndex: 0}, create('span', {className: 'room'}, count, bar), name);
      this.#bars.push({element, count, bar, name});
      this.#parent.append(element);
    }
    const most = Math.max(1, ...bars.map(({count}) => count));
    bars.forEach(({name, count, hint}, index) => {
      const parts = this.#bars[index];
      setText(parts.count, count === 0 ? '' : String(count));
      setText(parts.name, name);
      parts.bar.style.height = `${100 * count / most}%`;
      parts.element.dataset.hint = hint;
    });
  }
}
