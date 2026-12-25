import {svg} from './chart.js';
import {LiveList, addressOf, arrange, create, label, setText} from './dom.js';
import {duration, number} from './format.js';
import {crowdOf, loopsByBot, scriptTitle, share} from './trouble.js';

/**
 * What can be wrong with a bot, from the worst on, and how the page calls it.
 */
const STATES = [
  {name: 'stuck', title: 'Standing still', hint: 'No step, experience or item for 5 minutes'},
  {name: 'looping', title: 'Starting over', hint: 'One script started 10 times or more in 10 minutes'},
  {name: 'waiting', title: 'Waiting for others', hint: 'Standing still, because they trade or socialize'},
  {name: 'busy', title: 'Busy', hint: 'Everybody else'},
];

/**
 * Every online bot as a dot, of which those that something is wrong with are lit.
 */
export class Crowd {

  #share;

  #none;

  #dots;

  #lit;

  /**
   * The dots of the bots that nothing is known about, by the name of their state.
   */
  #plain = new Map(STATES.map(({name}) => [name, []]));

  #counts;

  /**
   * @param find Finds an element of the page.
   * @param chosen Called with the name of a bot that stands still when its dot is clicked.
   */
  constructor(find, chosen) {
    this.#share = find('#crowd-share');
    this.#none = find('#crowd-none');
    this.#dots = find('#crowd-dots');
    this.#lit = new Map();
    this.#counts = new Map(STATES.map(({name, title, hint}) => {
      const count = create('strong');
      const element = create('li', {tabIndex: 0}, create('span', {className: 'dot'}), count, ` ${title}`);
      element.dataset.state = name;
      element.dataset.hint = `${title}\n${hint}`;
      find('#crowd-states').append(element);
      return [name, count];
    }));
    this.#dots.addEventListener('click', event => {
      const {bot} = event.target.dataset;
      if (bot !== undefined && !event.ctrlKey && !event.metaKey && !event.shiftKey) {
        event.preventDefault();
        chosen(bot);
      }
    });
  }

  show(health) {
    const {counts, ...named} = crowdOf(health);
    setText(this.#share, health.bots === 0 ? '' : share(counts.busy, health.bots));
    this.#none.hidden = health.bots > 0;
    const lit = new Map();
    const dots = STATES.flatMap(({name}) => {
      const known = (named[name] ?? []).map(entry => {
        const key = `${name} ${entry.bot}`;
        const dot = this.#lit.get(key) ?? dotOf(name, entry);
        dot.dataset.hint = hintOf(name, entry, health.time);
        lit.set(key, dot);
        return dot;
      });
      return [...known, ...this.#plainDots(name, counts[name] - known.length)];
    });
    this.#lit = lit;
    arrange(this.#dots, dots);
    this.#counts.forEach((element, name) => setText(element, number(counts[name])));
  }

  /**
   * Finds as many dots without a name as there are bots.
   */
  #plainDots(state, count) {
    const dots = this.#plain.get(state);
    while (dots.length < count) {
      const dot = create('span', {className: 'dot'});
      dot.dataset.state = state;
      dots.push(dot);
    }
    return dots.slice(0, Math.max(0, count));
  }
}

/**
 * Makes the dot of a bot, which is a link to its page. The list beside the map has the same bots for the keyboard, so the
 * dots are left out there.
 */
function dotOf(state, {bot}) {
  const dot = create('a', {className: 'dot', href: addressOf(bot), tabIndex: -1});
  dot.dataset.state = state;
  if (state !== 'looping') {
    dot.dataset.bot = bot;
  }
  return dot;
}

function hintOf(state, entry, time) {
  if (state === 'looping') {
    return [entry.bot, ...entry.scripts.map(({script, starts}) => `${scriptTitle(script)}, ${starts} starts in 10 minutes`)]
        .join('\n');
  }
  const {bot, activity, script, zone, since} = entry;
  return [bot, `Stands still for ${duration(time - since)}`, [activity && label(activity), script && scriptTitle(script)]
      .filter(Boolean).join(', '), zone && label(zone)].filter(Boolean).join('\n');
}

/**
 * The bots that start a script over and over, each with a dial that turns once for every start.
 */
export class Loops {

  #none;

  #list;

  constructor(find) {
    this.#none = find('#loops-none');
    this.#list = new LiveList(find('#loops'), ({bot}) => bot, () => new Loop());
  }

  show({loops}) {
    const bots = loopsByBot(loops);
    this.#none.hidden = bots.length > 0;
    this.#list.show(bots);
  }
}

class Loop {

  element;

  #count = create('span', {className: 'count'});

  #dial;

  #name = create('a');

  #scripts = create('ul');

  constructor() {
    const drawing = svg('svg', {viewBox: '0 0 64 64'});
    drawing.append(svg('circle', {cx: 32, cy: 32, r: 27, class: 'track'}),
        svg('circle', {cx: 32, cy: 32, r: 27, class: 'hand', pathLength: 100}));
    this.#dial = create('span', {className: 'dial', ariaHidden: 'true'}, drawing, this.#count);
    this.element = create('li', {}, this.#dial, create('div', {}, this.#name, this.#scripts));
  }

  update({bot, starts, scripts}) {
    setText(this.#count, String(starts));
    setText(this.#name, bot);
    this.#name.href = addressOf(bot);
    const turn = `${secondsBetween(starts)}s`;
    if (this.#dial.style.getPropertyValue('--turn') !== turn) {
      this.#dial.style.setProperty('--turn', turn);
    }
    const lines = scripts.map(({script, starts}) =>
        `${scriptTitle(script)}, ${starts} times, about every ${secondsBetween(starts)} s`);
    while (this.#scripts.children.length > lines.length) {
      this.#scripts.lastChild.remove();
    }
    lines.forEach((line, index) => setText(this.#scripts.children[index]
        ?? this.#scripts.appendChild(create('li')), line));
  }
}

/**
 * Finds how many seconds pass between two starts of a script. The server counts those of the last 10 minutes.
 */
function secondsBetween(starts) {
  return Math.round(600 / starts);
}
