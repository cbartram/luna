import {create, setText} from './dom.js';
import {outline} from './trend.js';

const HOUR_MILLIS = 3_600_000;

const DAY_MILLIS = 24 * HOUR_MILLIS;

export const NOT_RECORDED = 'Not recorded';

/**
 * Finds a round number at or above a value that divides into four equal steps.
 */
export function roundTop(value) {
  if (value <= 4) {
    return 4;
  }
  const unit = 10 ** Math.floor(Math.log10(value));
  const step = [1, 1.2, 1.6, 2, 2.4, 3, 4, 5, 6, 8, 10].find(step => step * unit >= value);
  return Math.ceil(Number((step * unit).toPrecision(2)) / 4) * 4;
}

/**
 * Finds a round range around values that lie far above 0, so that small changes can be seen. It divides into four equal
 * steps, and begins at 0 if the values reach down to about half of the largest one.
 *
 * @returns {{bottom: number, top: number}}
 */
export function rangeOf(values) {
  const most = Math.max(0, ...values);
  const least = Math.min(most, ...values);
  if (least <= most / 2) {
    return {bottom: 0, top: roundTop(most)};
  }
  // A price that did not change lies in the middle.
  const spread = Math.max(most - least, most * 0.02, 4);
  const unit = 10 ** Math.floor(Math.log10(spread / 2));
  for (const step of [0.5, 1, 2, 2.5, 5, 10, 20].map(step => step * unit).filter(Number.isInteger)) {
    const middle = Math.round((most + least) / 2 / step) * step;
    // Room below and above, so that no line lies on an edge.
    if (middle - 2 * step < least && middle + 2 * step > most && middle >= 2 * step) {
      return {bottom: middle - 2 * step, top: middle + 2 * step};
    }
  }
  return {bottom: 0, top: roundTop(most)};
}

/**
 * Puts values on top of each other. Where one is missing, all of them are.
 *
 * @param lists The values of each layer, from the lowest up.
 * @returns {{floor: (number|null)[], top: (number|null)[]}[]} Where each layer begins and ends.
 */
export function stack(lists) {
  let floor = lists[0]?.map(value => value === null ? null : 0) ?? [];
  return lists.map(values => {
    const top = values.map((value, index) => value === null || floor[index] === null ? null : floor[index] + value);
    const layer = {floor, top};
    floor = top;
    return layer;
  });
}

/**
 * Draws the area between two lines, with a gap where a value is missing.
 */
export function band({floor, top}, places, height) {
  const runs = [];
  top.forEach((value, index) => {
    if (value === null) {
      return;
    }
    if (index === 0 || top[index - 1] === null) {
      runs.push([]);
    }
    runs.at(-1).push(index);
  });
  const point = (values, index) => `${places - values.length + index} ${Math.round(1e4 * (1 - values[index] / height)) / 100}`;
  return runs.map(run => `M${run.map(index => point(top, index)).join('L')}L`
      + `${run.toReversed().map(index => point(floor, index)).join('L')}Z`).join('');
}

/**
 * Makes a value between two gaps a dot, since a path that goes nowhere draws nothing.
 */
export function withDots(line) {
  return line.replace(/M([^ML]+)(?=M|$)/g, 'M$1L$1');
}

/**
 * Draws a dot for each value that is known, as a path that goes nowhere.
 */
function dotsOf(values, height) {
  return values.map((value, place) => {
    const point = `${place} ${Math.round(1e4 * (1 - value / height)) / 100}`;
    return value === null ? '' : `M${point}L${point}`;
  }).join('');
}

/**
 * Draws a bar around the place of each value above 0, which leaves a gap to its neighbors.
 *
 * @param floor Where each bar begins, if it stands on another one.
 */
export function barsOf(values, top, floor = []) {
  const at = value => Math.round(1e4 * (1 - value / top)) / 100;
  return values.map((value, place) => value > (floor[place] ?? 0)
      ? `M${place - 0.4} ${at(floor[place] ?? 0)}V${at(value)}h0.8V${at(floor[place] ?? 0)}Z` : '').join('');
}

/**
 * Finds the times to name below a chart: every four hours of a day, or every midnight of a week.
 *
 * @param from When the chart begins, in epoch milliseconds.
 * @param until When it ends.
 * @returns {{time: number, text: string}[]}
 */
export function timesBetween(from, until) {
  const days = until - from > 2 * DAY_MILLIS;
  const times = [];
  const next = new Date(from);
  next.setMinutes(0, 0, 0);
  while (next < until) {
    if (next >= from && next.getHours() % (days ? 24 : 4) === 0) {
      times.push({time: next.getTime(), text: days ? next.toLocaleDateString([], {weekday: 'short', day: 'numeric'})
          : next.toLocaleTimeString([], {hour: '2-digit', minute: '2-digit'})});
    }
    next.setTime(next.getTime() + HOUR_MILLIS);
  }
  return times;
}

/**
 * Values over a day or a week, as lines or as areas on top of each other. The pointer and the arrow keys read the values
 * of one time, and a table below has them all.
 */
export class TimeChart {

  #key = create('ul', {className: 'chart-key'});

  #drawing = svg('svg', {preserveAspectRatio: 'none', 'aria-hidden': 'true'});

  #scale = create('div', {className: 'chart-scale', ariaHidden: 'true'});

  #times = create('div', {className: 'chart-times', ariaHidden: 'true'});

  #starts = create('div', {className: 'chart-starts', ariaHidden: 'true'});

  #cursor = create('div', {className: 'cursor', hidden: true});

  #plot = create('div', {className: 'chart-plot', tabIndex: 0, role: 'img'}, this.#drawing, this.#starts, this.#cursor);

  #tip = create('div', {className: 'chart-tip', role: 'status', hidden: true});

  #none = create('p', {className: 'chart-none soft', hidden: true}, 'Nothing was measured in this time yet.');

  #table = create('table', {className: 'grid'});

  #details = create('details', {className: 'chart-table'}, create('summary', {}, 'Show as table'),
      create('div', {className: 'grid-frame'}, this.#table));

  #shown;

  /**
   * Whether a time that does not fit under the chart is left out.
   */
  #fit = false;

  #pointed;

  #focused;

  /**
   * @param parent The element for the chart.
   */
  constructor(parent) {
    parent.append(this.#key, create('div', {className: 'chart'}, this.#scale, this.#plot, this.#times, this.#tip,
        this.#none), this.#details);
    // A finger does not move before it presses.
    for (const type of ['pointerdown', 'pointermove']) {
      this.#plot.addEventListener(type, event => {
        const {left, width} = this.#plot.getBoundingClientRect();
        const {places, pad} = this.#shown;
        this.#pointed = Math.round((event.clientX - left) / width * (places - 1 + 2 * pad) - pad);
        this.#mark();
      });
    }
    this.#plot.addEventListener('pointerleave', () => {
      this.#pointed = undefined;
      this.#mark();
    });
    this.#plot.addEventListener('focus', () => {
      this.#focused = this.#plot.matches(':focus-visible') ? this.#shown.places - 1 : undefined;
      this.#mark();
    });
    this.#plot.addEventListener('blur', () => {
      this.#focused = undefined;
      this.#mark();
    });
    this.#plot.addEventListener('keydown', event => {
      const step = {ArrowLeft: -1, ArrowRight: 1}[event.key];
      if (step) {
        event.preventDefault();
        this.#focused = Math.min(this.#shown.places - 1, Math.max(0, (this.#focused ?? this.#shown.places) + step));
        this.#mark();
      }
    });
    this.#details.addEventListener('toggle', () => this.#fillTable());
    if (globalThis.ResizeObserver) {
      new ResizeObserver(() => this.#fitTimes()).observe(this.#times);
    }
  }

  /**
   * @param name What the chart shows, for screen readers.
   * @param from When the first value begins, in epoch milliseconds.
   * @param seconds How long each value lasts.
   * @param places How many values there are.
   * @param series The lines or layers. Each has a `name`, a `color`, `dashed` for a limit, and one number in its `values`
   *     for each place, or null where nothing is known. One whose records begin elsewhere has `unrecorded` and
   *     `unrecordedText` of its own, which stand for those of the chart. `more(place)` can return further lines for the readout.
   *     A series that is `dotted` is a dot for each value instead of a line, and its `shape` can make the dots `square`
   *     or a `ring`.
   * @param fitted Whether the scale may begin above 0, which only lines can do.
   * @param bars Whether each value is a bar instead of a point of a line. There is only one series then, unless they are
   *     stacked.
   * @param stacked Whether they lie on top of each other, from the first one up.
   * @param starts When the server started, in epoch milliseconds.
   * @param unrecorded How many places at the start are from before the records. They are shaded, and what has no value
   *     there is written as not recorded.
   * @param unrecordedText How that is written, where only some of the records are meant.
   * @param fitTimes Whether to leave out a time that would be cut off at an end of the chart.
   * @param text Writes a value.
   * @param scale Writes a value beside the chart.
   */
  show({name, from, seconds, places, series, stacked = false, fitted = false, bars = false, starts = [], unrecorded = 0,
    unrecordedText = NOT_RECORDED, fitTimes = false, text, scale = text}) {
    // A bar that is missing leaves those above it standing.
    const layers = stacked ? stack(series.map(({values}) => bars ? values.map(value => value ?? 0) : values)) : [];
    const all = (stacked ? layers.at(-1)?.top ?? [] : series.flatMap(({values}) => values)).filter(value => value !== null);
    const {bottom, top} = fitted ? rangeOf(all) : {bottom: 0, top: roundTop(Math.max(0, ...all))};
    const height = top - bottom;
    // A value stands at the time its step begins, so the last one is at the right edge.
    const until = from + (places - 1) * seconds * 1000;
    // Stacked bars have room for half a bar at each end.
    const pad = stacked && bars ? 0.5 : 0;
    this.#shown = {name, from, seconds, places, pad, unrecorded, unrecordedText, series, text};
    this.#fit = fitTimes;
    this.#none.hidden = all.length > 0;
    this.#details.hidden = all.length === 0;

    this.#key.hidden = series.length < 2;
    this.#key.replaceChildren(...series.map(({name, color, dashed, dotted, shape}) => {
      const mark = create('span',
          {className: `mark${dashed ? ' dashed' : ''}${dotted ? ` dot ${shape ?? ''}` : ''}${stacked ? ' area' : ''}`});
      mark.style.setProperty('--mark', color);
      return create('li', {}, mark, name);
    }), ...unrecorded > 0 ? [create('li', {}, create('span', {className: 'mark area unrecorded'}), unrecordedText)] : []);

    this.#drawing.classList.toggle('with-bars', bars);
    this.#drawing.setAttribute('viewBox', `${pad === 0 ? 0 : -pad} 0 ${places - 1 + 2 * pad} 100`);
    this.#drawing.replaceChildren(
        ...unrecorded > 0 ? [svg('path', {class: 'unrecorded', d: `M${-pad} 0H${unrecorded - 0.5}V100H${-pad}Z`})] : [],
        ...[0, 25, 50, 75, 100].map(y => svg('path', {class: 'rule', d: `M${pad === 0 ? 0 : -pad} ${y}L${places - 1 + pad} ${y}`})),
        ...series.flatMap(({values, color, dashed, dotted, shape}, index) => {
          const above = values.map(value => value === null ? null : value - bottom);
          const path = svg('path', stacked && bars ? {class: 'stacked-bar', d: barsOf(layers[index].top, top, layers[index].floor)}
              : stacked ? {class: 'layer', d: band(layers[index], places, top)}
              : bars ? {class: 'bar', d: barsOf(values, top)}
                  : dotted ? {class: `line dotted ${shape ?? ''}`, d: dotsOf(above, height)}
                      : {class: dashed ? 'line dashed' : 'line', d: withDots(outline(above, places, height).line)});
          path.style.setProperty('--mark', color);
          // A ring is a dot with a smaller one of the background on it.
          return shape === 'ring' ? [path, svg('path', {class: 'line dotted hole', d: path.getAttribute('d')})] : [path];
        }));
    this.#scale.replaceChildren(...[4, 3, 2, 1, 0].map(quarter => create('span', {}, scale(bottom + height * quarter / 4))));

    const leftOf = time => `${100 * ((time - from) / (seconds * 1000) + pad) / (places - 1 + 2 * pad)}%`;
    this.#times.replaceChildren(...timesBetween(from, until).map(({time, text}) => {
      const element = create('span', {}, text);
      element.style.left = leftOf(time);
      return element;
    }));
    this.#fitTimes();
    this.#starts.replaceChildren(...starts.filter(time => time >= from).map(time => {
      const element = create('span', {title: `Server started ${momentOf(time)}`});
      element.style.left = leftOf(Math.min(time, until));
      return element;
    }));
    const last = series.map(({name, values}) => `${name} ${writeLast(values, text)}`).join(', ');
    this.#plot.ariaLabel = `${name}. Last: ${last}. The left and right arrow keys read single values.`;
    this.#mark();
    this.#fillTable();
  }

  /**
   * Hides the times that would be cut off, if that was asked for.
   */
  #fitTimes() {
    const width = this.#times.clientWidth;
    for (const time of this.#times.children) {
      const half = time.offsetWidth / 2;
      time.style.visibility = this.#fit && width > 0 && (time.offsetLeft < half || time.offsetLeft > width - half)
          ? 'hidden' : '';
    }
  }

  /**
   * Shows the values of the time under the pointer or the keyboard.
   */
  #mark() {
    const {from, seconds, places, pad, unrecorded, unrecordedText, series, text} = this.#shown;
    const chosen = this.#pointed ?? this.#focused;
    const hidden = chosen === undefined;
    this.#cursor.hidden = this.#tip.hidden = hidden;
    if (hidden) {
      return;
    }
    const place = Math.min(places - 1, Math.max(0, chosen));
    const known = series.some(({values}) => values[place] !== null);
    const before = place < unrecorded;
    const at = (place + pad) / (places - 1 + 2 * pad);
    this.#cursor.style.left = `${100 * at}%`;
    this.#tip.style.setProperty('--at', at);
    this.#tip.classList.toggle('before', place > places / 2);
    this.#tip.replaceChildren(create('p', {className: 'soft'}, momentOf(from + place * seconds * 1000)),
        ...known ? series.toReversed()
            .filter(one => one.values[place] !== null || place < (one.unrecorded ?? unrecorded)).flatMap(
            ({name, color, values, more, unrecordedText: own = unrecordedText}) => {
              const mark = create('span', {className: 'mark area'});
              mark.style.setProperty('--mark', color);
              const missing = values[place] === null;
              return [create('p', {}, mark, name, create('strong', {}, missing ? own : text(values[place]))),
                ...(missing ? [] : more?.(place) ?? []).map(line => create('p', {className: 'soft more'}, line))];
            }) : [create('p', {}, before ? unrecordedText : 'Nothing is known')]);
  }

  /**
   * Fills the table while it is open.
   */
  #fillTable() {
    if (!this.#details.open || this.#shown === undefined) {
      return;
    }
    const {from, seconds, places, unrecorded, unrecordedText, series, text} = this.#shown;
    const rows = [];
    for (let place = places - 1; place >= 0; place--) {
      if (place < unrecorded || series.some(({values}) => values[place] !== null)) {
        rows.push(create('tr', {}, create('th', {scope: 'row'}, momentOf(from + place * seconds * 1000)),
            ...series.map(one => create('td', {className: 'number'}, one.values[place] !== null ? text(one.values[place])
                : place < (one.unrecorded ?? unrecorded) ? one.unrecordedText ?? unrecordedText : ''))));
      }
    }
    this.#table.replaceChildren(create('thead', {}, create('tr', {}, create('th', {scope: 'col'}, 'From'),
        ...series.map(({name}) => create('th', {scope: 'col', className: 'number'}, name)))), create('tbody', {}, ...rows));
  }
}

function writeLast(values, text) {
  const last = values.findLast(value => value !== null);
  return last === undefined ? 'unknown' : text(last);
}

/**
 * Writes a moment with its day.
 */
export function momentOf(time) {
  return new Date(time).toLocaleString([], {weekday: 'short', day: 'numeric', month: 'short', hour: '2-digit',
    minute: '2-digit'});
}

/**
 * A small line without a scale, for a table. It is as wide as the time it stands for.
 */
export class Spark {

  #line = svg('path', {class: 'line'});

  element = create('span', {className: 'spark'});

  constructor() {
    const drawing = svg('svg', {viewBox: '0 0 100 100', preserveAspectRatio: 'none', 'aria-hidden': 'true'});
    drawing.append(this.#line);
    this.element.append(drawing);
  }

  /**
   * @param points The values from a `time` on, with the oldest first, each with its `price`.
   * @param before The value before the first of them.
   * @param from When the line begins.
   * @param until When it ends.
   */
  show(points, before, from, until) {
    const prices = [before, ...points.map(({price}) => price)];
    const least = Math.min(...prices);
    const most = Math.max(...prices);
    const y = price => most === least ? 50 : Math.round(10 * (95 - 90 * (price - least) / (most - least))) / 10;
    const x = time => Math.round(1000 * Math.min(1, Math.max(0, (time - from) / (until - from)))) / 10;
    this.#line.setAttribute('d', `M0 ${y(before)}${points.map(({time, price}) => `H${x(time)}V${y(price)}`).join('')}H100`);
  }
}

/**
 * Creates an element of a drawing with its attributes.
 */
export function svg(tag, attributes) {
  const element = document.createElementNS('http://www.w3.org/2000/svg', tag);
  Object.entries(attributes).forEach(([name, value]) => element.setAttribute(name, value));
  return element;
}
