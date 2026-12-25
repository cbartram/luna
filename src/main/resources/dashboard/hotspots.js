import {writeAddress} from './address.js';
import {BANDS, atlas, bandOf} from './atlas.js';
import {Choices} from './choices.js';
import {LiveList, addressOf, compareText, create, label, setText} from './dom.js';
import {clock, duration, number} from './format.js';
import {putBeside} from './tip.js';
import {placeAround, placeBetween, plainly, scriptTitle, startOf, timesUsual, trendText} from './trouble.js';
import {MapView} from './view.js';

/**
 * What the map shows. The styles have the color of each as a variable of its name.
 */
const KINDS = {
  stuck: {
    title: 'Standing still',
    about: 'Bots without a step, experience, or an item gained or lost for 5 minutes or longer. Those that stand for the longest time come first.',
    none: 'Every bot is doing something.',
  },
  trips: {
    title: 'Failed trips',
    about: 'Where trips went that a bot gave up after every attempt, by region. The dashed line begins where the last one got stuck.',
    none: 'No trip has failed.',
  },
  waiting: {
    title: 'Waiting for others',
    about: 'Bots that stand still because they trade or socialize.',
    none: 'No bot waits for others.',
  },
};

/**
 * The size of a region with failed trips on the map, in pixels from its middle. The area stands for how many failed.
 */
const LEAST_BUBBLE = 9;
const LARGEST_BUBBLE = 34;

/**
 * How close the map goes to a bot or a trip, and how close it is at most when it shows all of them, in pixels for each
 * tile.
 */
const SPOT_PIXELS = 5;
const OVERVIEW_PIXELS = 3;

/**
 * How close the map of the fleet is when a link leads to a tile, in pixels for each.
 */
const TILE_PIXELS = 6;

const FLIGHT_MILLIS = 650;

/**
 * How many of the bots on one tile the tip names.
 */
const MOST_NAMED = 5;

const reducedMotion = matchMedia('(prefers-reduced-motion: reduce)');

/**
 * A map of where bots stand still and where trips fail, and the list of them beside it. What is chosen or pointed at in
 * one is marked in the other.
 */
export class Hotspots {

  #canvas;

  #view;

  #tip;

  #note;

  #list;

  #rows;

  #about;

  #none;

  #figure;

  #kinds;

  #bands;

  #changed;

  #kind = 'stuck';

  #band = BANDS[0].name;

  /**
   * The key of the chosen spot, or undefined.
   */
  #chosen;

  /**
   * The keys of the spots under the pointer on the map and in the list.
   */
  #onMap;

  #inList;

  #spots = [];

  #health;

  /**
   * Whether the map still has to go to where the trouble is, because it was not shown before.
   */
  #opening = true;

  #flight;

  #open = false;

  #redraw = () => this.#draw();

  /**
   * @param find Finds an element of the page.
   * @param changed Called after somebody chose something here.
   */
  constructor(find, changed) {
    this.#changed = changed;
    this.#canvas = find('#hotspot-map');
    this.#tip = find('#hotspot-tip');
    this.#note = find('#hotspot-note');
    this.#list = find('#hotspot-list');
    this.#about = find('#hotspots-about');
    this.#none = find('#hotspots-none');
    this.#figure = find('#hotspots-figure');
    this.#view = new MapView(this.#canvas, {
      hovered: (markers, point) => this.#hover(markers, point),
      clicked: markers => this.#click(markers),
      moved: () => cancelAnimationFrame(this.#flight),
    });
    this.#view.wheel = false;
    find('#hotspot-zoom-in').addEventListener('click', () => this.#view.zoom(1.5));
    find('#hotspot-zoom-out').addEventListener('click', () => this.#view.zoom(1 / 1.5));
    find('#hotspot-fit').addEventListener('click', () => this.#fly(this.#overview()));
    this.#kinds = new Choices(find('#hotspot-kinds'),
        Object.entries(KINDS).map(([name, {title}]) => ({name, title, band: name})), kind => {
          this.#kind = kind;
          this.#chosen = undefined;
          this.#changed();
        });
    this.#bands = new Choices(find('#hotspot-bands'), BANDS, band => {
      this.#goToBand(band);
      this.#chosen = undefined;
      this.#changed();
    });
    this.#rows = new LiveList(this.#list, ({key}) => key, () => new Row({
      chosen: key => {
        this.#chosen = key === this.#chosen ? undefined : key;
        this.#changed();
        this.#goToChosen();
      },
      pointed: key => {
        this.#inList = key;
        this.#draw();
      },
    }));
  }

  /**
   * What somebody chose, as short texts. Each is undefined while it is what the page starts with.
   */
  get state() {
    return {
      show: this.#kind === 'stuck' ? undefined : this.#kind,
      spot: this.#chosen,
    };
  }

  /**
   * Goes to a {@link state}. What makes no sense is left out.
   */
  set state({show, spot}) {
    this.#kind = Object.hasOwn(KINDS, show ?? '') ? show : 'stuck';
    this.#chosen = spot;
    this.#opening = true;
  }

  /**
   * Has to be called when the page is opened, and {@link close} when it is hidden.
   */
  open() {
    if (!this.#open) {
      this.#open = true;
      atlas.follow(this.#redraw);
      atlas.refresh();
      atlas.load();
    }
  }

  close() {
    this.#open = false;
    atlas.unfollow(this.#redraw);
    cancelAnimationFrame(this.#flight);
    this.#view.leave();
    this.#tip.hidden = true;
    this.#onMap = undefined;
    this.#inList = undefined;
  }

  show(health) {
    const fresh = health !== this.#health;
    this.#health = health;
    atlas.load();
    const standing = health.standing.map(entry => ({
      key: entry.bot,
      kind: entry.waiting ? 'waiting' : 'stuck',
      value: health.time - entry.since,
      ...entry,
    }));
    const trips = health.trips.map(entry => ({
      key: `${entry.position.x >> 6},${entry.position.y >> 6}`,
      kind: 'trips',
      value: entry.day,
      start: startOf(entry.text),
      ...entry,
    }));
    this.#spots = [...standing, ...trips].map(spot => ({...spot, band: bandOf(spot.position)}));
    const chosen = this.#spotOf(this.#chosen);
    if (fresh) {
      // What an answer from before the page was opened does not have can still be in the next one.
      this.#chosen = chosen?.key;
    }
    this.#kind = chosen?.kind ?? this.#kind;

    const counts = {stuck: health.standingInAll, waiting: health.waitingInAll, trips: health.trips.length};
    this.#kinds.show(this.#kind, new Map(Object.entries(counts)));
    const {about, none} = KINDS[this.#kind];
    setText(this.#about, about);
    setText(this.#none, counts[this.#kind] === 0 ? none
        : 'More bots stand still than the server names. Those that do not wait for others come first.');
    const listed = this.#spots.filter(({kind}) => kind === this.#kind);
    this.#none.hidden = listed.length > 0;
    const most = Math.max(...listed.map(({value}) => value));
    this.#rows.show(listed.map(spot => ({...spot, part: spot.value / most, chosen: spot.key === this.#chosen})), health);
    this.#showFigure();

    if (this.#opening) {
      this.#opening = !fresh && this.#chosen !== undefined && !chosen;
      if (chosen) {
        this.#band = chosen.band;
      } else if (listed.length > 0 && !listed.some(({band}) => band === this.#band)) {
        this.#band = listed[0].band;
      }
      this.#jump(chosen ? this.#placeOf(chosen) : this.#overview());
      this.#scrollToChosen();
    }
    this.#draw();
  }

  /**
   * Chooses a bot that stands still and brings the map into view.
   */
  choose(key) {
    this.#chosen = key;
    this.#changed();
    this.#scrollToChosen();
    this.#canvas.scrollIntoView({block: 'center', behavior: reducedMotion.matches ? 'instant' : 'smooth'});
    this.#goToChosen();
  }

  #spotOf(key) {
    return key === undefined ? undefined : this.#spots.find(spot => spot.key === key);
  }

  #showFigure() {
    const {trips, time, since} = this.#health;
    const total = {day: sum(trips, ({day}) => day), hour: sum(trips, ({hour}) => hour)};
    const trend = trendText(timesUsual(total, time - since));
    setText(this.#figure, trips.length === 0 ? ''
        : [`${number(total.hour)} failed trips in the last hour`, trend].filter(Boolean).join(', '));
  }

  /**
   * Finds the place from which all the trouble in the chosen part of the world can be seen, or undefined without any.
   */
  #overview() {
    const tiles = this.#spots.filter(({band}) => band === this.#band).map(({position}) => position);
    return this.#around(tiles, OVERVIEW_PIXELS);
  }

  /**
   * Finds the place that shows a spot, and for a trip also where it got stuck.
   */
  #placeOf({position, start, band}) {
    return this.#around([position, ...start && bandOf(start) === band ? [start] : []], SPOT_PIXELS);
  }

  #around(tiles, closest) {
    const {clientWidth, clientHeight} = this.#canvas;
    return tiles.length === 0 || clientWidth === 0 ? undefined
        : placeAround(tiles, clientWidth, clientHeight, closest);
  }

  #goToChosen() {
    const spot = this.#spotOf(this.#chosen);
    if (!spot) {
      return;
    }
    if (spot.band === this.#band) {
      this.#fly(this.#placeOf(spot));
    } else {
      this.#band = spot.band;
      this.#jump(this.#placeOf(spot));
      this.#draw();
    }
  }

  #goToBand(band) {
    this.#band = band;
    this.#jump(this.#overview());
  }

  /**
   * Shows a place at once, or everything if it is undefined.
   */
  #jump(place) {
    cancelAnimationFrame(this.#flight);
    this.#view.go(this.#scene(), place);
  }

  /**
   * Moves the map to a place, as far as somebody wants to see it move.
   */
  #fly(to) {
    const from = this.#view.place;
    if (to === undefined || from === undefined || reducedMotion.matches) {
      this.#jump(to);
      return;
    }
    cancelAnimationFrame(this.#flight);
    const started = performance.now();
    const step = now => {
      const part = Math.min(1, Math.max(0, now - started) / FLIGHT_MILLIS);
      const {x, y, zoom} = placeBetween(from, to, part * part * (3 - 2 * part));
      this.#view.center(x - 0.5, y - 0.5, zoom);
      if (part < 1) {
        this.#flight = requestAnimationFrame(step);
      }
    };
    this.#flight = requestAnimationFrame(step);
  }

  #draw() {
    if (!this.#health) {
      return;
    }
    const counts = new Map();
    this.#spots.filter(({kind}) => kind === this.#kind)
        .forEach(({band}) => counts.set(band, (counts.get(band) ?? 0) + 1));
    this.#bands.show(this.#band, counts);
    BANDS.forEach(({name}) => this.#bands.hide(name, name !== this.#band && name !== BANDS[0].name
        && !this.#spots.some(({band}) => band === name)));
    this.#note.hidden = !atlas.empty;
    this.#view.update(this.#scene());
  }

  /**
   * The world with every spot on it. The spots of the other kinds are faint, and the one that is pointed at or chosen is
   * drawn last.
   */
  #scene() {
    const pointed = this.#onMap ?? this.#inList;
    const inBand = this.#spots.filter(({band}) => band === this.#band);
    const most = Math.max(1, ...this.#spots.filter(({kind}) => kind === 'trips').map(({day}) => day));
    const importance = ({key, kind}) => key === pointed ? 3 : key === this.#chosen ? 2 : kind === this.#kind ? 1 : 0;
    const markers = inBand
        .sort((a, b) => importance(a) - importance(b) || (b.kind === 'trips') - (a.kind === 'trips') || b.value - a.value)
        .map(spot => markerOf(spot, {
          faint: importance(spot) === 0,
          marked: importance(spot) > 1,
          size: Math.max(LEAST_BUBBLE, LARGEST_BUBBLE * Math.sqrt(spot.day / most)),
        }));
    const chosen = this.#spotOf(this.#chosen);
    const trips = inBand.filter(({key, start}) => (key === pointed || key === this.#chosen) && start
        && bandOf(start) === this.#band);
    return {
      bounds: atlas.boundsOf(this.#band, inBand.map(({position}) => position)),
      images: atlas.layers(this.#band, chosen?.band === this.#band ? chosen.position.plane : 0),
      markers,
      under: (context, pointOf) => trips.forEach(({start, position}) =>
          drawTrip(context, pointOf(start.x, start.y), pointOf(position.x, position.y))),
    };
  }

  #hover(markers, point) {
    const spots = spotsOf(markers);
    this.#tip.hidden = spots.length === 0;
    if (spots.length > 0) {
      const more = spots.length - MOST_NAMED;
      setText(this.#tip, [...spots.slice(0, MOST_NAMED).map(spot => summaryOf(spot)),
        ...more > 0 ? [`and ${more} more`] : []].join('\n'));
      putBeside(this.#tip, point);
    }
    const key = spots[0]?.key;
    if (key !== this.#onMap) {
      this.#onMap = key;
      for (const row of this.#list.children) {
        row.classList.toggle('pointed', row.dataset.key === key);
      }
      this.#view.update(this.#scene());
    }
  }

  /**
   * Chooses what was clicked. Several bots on one tile take turns.
   */
  #click(markers) {
    if (markers.length === 0) {
      return;
    }
    const keys = spotsOf(markers).map(({key}) => key);
    this.#chosen = keys[(keys.indexOf(this.#chosen) + 1) % keys.length];
    this.#changed();
    this.#scrollToChosen();
  }

  /**
   * Scrolls the list, and not the page, to the chosen spot.
   */
  #scrollToChosen() {
    const row = this.#list.querySelector('.chosen');
    if (row) {
      const {top, bottom} = row.getBoundingClientRect();
      const frame = this.#list.getBoundingClientRect();
      if (top < frame.top || bottom > frame.bottom) {
        this.#list.scrollTop += top - frame.top;
      }
    }
  }
}

/**
 * An entry of the list beside the map. The chosen one says more.
 */
class Row {

  element;

  #name = create('span', {className: 'name'});

  #value = create('span', {className: 'value'});

  #note = create('span', {className: 'note'});

  #bar = create('span', {className: 'bar'});

  #button;

  #more = create('div', {className: 'more', hidden: true});

  #facts = create('p');

  #reason = create('p', {className: 'reason'});

  #bot = create('a');

  #map = create('a', {}, 'Show on the large map');

  #key;

  /**
   * @param listener Has the methods `chosen(key)` for a click and `pointed(key)` for the mouse, with undefined once it
   *     is elsewhere.
   */
  constructor(listener) {
    this.#button = create('button', {type: 'button'}, this.#name, this.#value, this.#note, this.#bar);
    this.#button.addEventListener('click', () => listener.chosen(this.#key));
    this.#more.append(this.#facts, this.#reason, create('p', {className: 'links'}, this.#bot, this.#map));
    this.element = create('li', {}, this.#button, this.#more);
    this.element.addEventListener('pointerenter', () => listener.pointed(this.#key));
    this.element.addEventListener('pointerleave', () => listener.pointed(undefined));
  }

  update(spot, {time, since}) {
    const {key, kind, bot, script, activity, position, value, part, chosen} = spot;
    this.#key = key;
    this.element.dataset.key = key;
    this.element.dataset.band = kind;
    this.element.classList.toggle('chosen', chosen);
    this.#button.ariaExpanded = String(chosen);
    this.#more.hidden = !chosen;
    this.#bar.style.width = `${100 * part}%`;
    const tile = `${position.x}, ${position.y}, ${position.plane}`;
    if (kind === 'trips') {
      setText(this.#name, placeName(spot));
      setText(this.#value, number(value));
      setText(this.#note, [`${number(spot.hour)} in the last hour`, trendText(timesUsual(spot, time - since))]
          .filter(Boolean).join(', '));
      setText(this.#facts, `The last trip went to ${tile}.`);
      setText(this.#reason, plainly(spot.text));
      setText(this.#bot, `Last by ${bot}`);
    } else {
      setText(this.#name, bot);
      setText(this.#value, duration(value));
      setText(this.#note, [script && scriptTitle(script), placeName(spot)].filter(Boolean).join(', '));
      setText(this.#facts, `${activity ? label(activity) : 'No activity'}, at ${tile} since ${clock(spot.since)}.`);
      setText(this.#reason, script ?? 'No script runs.');
      setText(this.#bot, 'Open the bot');
    }
    this.#bot.href = addressOf(bot);
    this.#map.href = addressOnMap(position);
  }
}

/**
 * Reads the spots of some markers. Their order stays the same while the map draws one or the other last.
 */
function spotsOf(markers) {
  return markers.map(({spot}) => spot).sort((a, b) => compareText(a.key, b.key));
}

function placeName({zone, band, position}) {
  if (zone !== undefined) {
    return label(zone);
  }
  const {title} = BANDS.find(({name}) => name === band);
  return band === BANDS[0].name ? `Around ${position.x}, ${position.y}` : title;
}

function summaryOf(spot) {
  const {kind, bot, script, value, hour} = spot;
  return kind === 'trips' ? `${placeName(spot)}: ${number(value)} failed trips, ${number(hour)} in the last hour`
      : `${bot}: ${duration(value)}${script ? `, ${scriptTitle(script)}` : ''}`;
}

/**
 * Writes the address of the map of the fleet with a tile in its middle.
 */
function addressOnMap(position) {
  const {x, y, plane} = position;
  const band = bandOf(position);
  return writeAddress('map', {
    band: band === BANDS[0].name ? undefined : band,
    plane: plane === 0 ? undefined : String(plane),
    at: `${x},${y},${TILE_PIXELS}`,
  });
}

/**
 * Makes the marker of a spot for the {@link MapView}: a dot for a bot, and a bubble for the failed trips of a region.
 */
function markerOf(spot, {faint, marked, size}) {
  const {kind, position: {x, y}} = spot;
  const trips = kind === 'trips';
  const color = colorOf(kind);
  return {spot, x, y, reach: trips ? size : undefined, draw(context, left, top, radius) {
    const reach = trips ? size : radius;
    context.globalAlpha = faint ? 0.4 : 1;
    if (marked) {
      circle(context, left, top, reach + 5);
      context.lineWidth = 5;
      context.strokeStyle = '#0b0b0b';
      context.stroke();
      context.lineWidth = 2;
      context.strokeStyle = '#ffffff';
      context.stroke();
    }
    circle(context, left, top, reach);
    // Two rings keep it apart from any ground and from the marks it overlaps.
    context.lineWidth = 4;
    context.strokeStyle = '#0b0b0b';
    context.stroke();
    context.lineWidth = 2;
    context.strokeStyle = trips ? color : '#ffffff';
    context.stroke();
    context.fillStyle = color;
    context.globalAlpha *= trips ? 0.45 : 1;
    context.fill();
    context.globalAlpha = 1;
  }};
}

function circle(context, x, y, radius) {
  context.beginPath();
  context.arc(x, y, radius, 0, 2 * Math.PI);
}

/**
 * Draws the way that a trip did not get to its end.
 */
function drawTrip(context, from, to) {
  context.lineCap = 'round';
  for (const [color, width] of [['#0b0b0b', 5], [colorOf('trips'), 2.5]]) {
    context.strokeStyle = color;
    context.lineWidth = width;
    context.setLineDash([]);
    circle(context, from.x, from.y, 4);
    context.stroke();
    context.setLineDash([7, 7]);
    context.beginPath();
    context.moveTo(from.x, from.y);
    context.lineTo(to.x, to.y);
    context.stroke();
  }
}

const colors = new Map();

/**
 * Finds the color of a kind, which the styles have.
 */
function colorOf(kind) {
  if (!colors.has(kind)) {
    colors.set(kind, getComputedStyle(document.documentElement).getPropertyValue(`--${kind}`));
  }
  return colors.get(kind);
}

function sum(entries, valueOf) {
  return entries.reduce((total, entry) => total + valueOf(entry), 0);
}
