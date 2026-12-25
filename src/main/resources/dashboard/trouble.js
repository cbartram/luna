/**
 * How many milliseconds the server counts back at most.
 */
const DAY = 86_400_000;

const HOUR = 3_600_000;

/**
 * How long the server has to have counted before an hour can be compared with the ones before it.
 */
const LEAST_BEFORE = 2 * HOUR;

/**
 * How much there has to be in the last hour, or usually is in an hour, for a comparison to mean something.
 */
const LEAST_COUNT = 5;

/**
 * How long a script has to have run for its trouble per hour to mean something, in hours.
 */
const LEAST_HOURS = 0.05;

/**
 * Where the steps of {@link rateStep} begin, in lines about trouble for each hour that bots ran the script.
 */
export const RATES = [3, 10, 30, 100];

/**
 * Sorts the online bots by the worst that is wrong with them. A bot counts once: one that stands still and starts a
 * script over and over stands still. Only a bot that stands still without being named counts for both.
 *
 * @param health The answer of the server.
 * @returns {{stuck: object[], looping: object[], waiting: object[], counts: {stuck: number, looping: number,
 *     waiting: number, busy: number}}} What the server said about each bot that it named, and how many bots there are
 *     of each kind. The server names only so many, so a count can be higher than the length of its list.
 */
export function crowdOf({bots, standing, standingInAll, waitingInAll, loops}) {
  const stuck = standing.filter(({waiting}) => !waiting);
  const stuckNames = new Set(stuck.map(({bot}) => bot));
  const looping = loopsByBot(loops).filter(({bot}) => !stuckNames.has(bot));
  const loopingNames = new Set(looping.map(({bot}) => bot));
  const allWaiting = standing.filter(({waiting}) => waiting);
  const waiting = allWaiting.filter(({bot}) => !loopingNames.has(bot));
  const counts = {
    stuck: standingInAll,
    looping: looping.length,
    waiting: waitingInAll - (allWaiting.length - waiting.length),
  };
  return {stuck, looping, waiting,
    counts: {...counts, busy: Math.max(0, bots - counts.stuck - counts.looping - counts.waiting)}};
}

/**
 * Gathers the scripts that start over and over by the bot that runs them. Bots and their scripts keep their order.
 *
 * @returns {{bot: string, starts: number, scripts: {script: string, starts: number}[]}[]} Each bot with its scripts and
 *     the most starts that one of them had.
 */
export function loopsByBot(loops) {
  const bots = new Map();
  for (const {bot, script, starts} of loops) {
    const found = bots.get(bot) ?? {bot, starts: 0, scripts: []};
    found.starts = Math.max(found.starts, starts);
    found.scripts.push({script, starts});
    bots.set(bot, found);
  }
  return [...bots.values()];
}

/**
 * Writes a part of a whole in percent. It never says that all is well while something is not, or the other way round.
 */
export function share(part, whole) {
  if (part === whole) {
    return '100%';
  }
  const percent = Math.floor(1000 * part / whole) / 10;
  return percent === 0 && part > 0 ? '< 0.1%' : `${percent}%`;
}

/**
 * Compares the last hour with a usual one, which is the average of the time before it.
 *
 * @param count How much there was in the last `hour`, and in the last `day` or since the server began to count.
 * @param counted For how long the server has counted, in milliseconds.
 * @returns {number|undefined} How many times the usual the last hour had, or undefined if that would mean nothing.
 */
export function timesUsual({day, hour}, counted) {
  const before = Math.min(counted, DAY) - HOUR;
  if (before < LEAST_BEFORE) {
    return undefined;
  }
  const usual = (day - hour) * HOUR / before;
  return usual === 0 || Math.max(usual, hour) < LEAST_COUNT ? undefined : hour / usual;
}

/**
 * Says how the last hour compares with a usual one, or undefined if it is not known.
 */
export function trendText(times) {
  if (times === undefined) {
    return undefined;
  }
  if (times > 0.67 && times < 1.5) {
    return 'about as many as usual';
  }
  return times === 0 ? 'fewer than usual'
      : times < 1 ? `${Math.ceil(100 * times)}% of the usual` : `${times.toFixed(1)} times the usual`;
}

/**
 * Finds how often a script has trouble for each hour that bots run it, or undefined if they hardly ran it.
 */
export function rateOf({day, hours}) {
  return hours < LEAST_HOURS ? undefined : day / hours;
}

/**
 * Finds the step of a rate, from 0 for a script that hardly has trouble to the number of {@link RATES}.
 */
export function rateStep(rate) {
  return RATES.filter(least => rate >= least).length;
}

/**
 * Makes the name of a script's class readable: SellToStoreBotScript becomes Sell To Store.
 */
export function scriptTitle(script) {
  const words = script.replace(/(Bot)?(Script|Coordinator)$/, '').replace(/([a-z\d])([A-Z])/g, '$1 $2');
  return script === 'None' ? 'No script' : words === '' ? script : words;
}

const POSITION = /Position\{x=(\d+), y=(\d+), z=(\d+)}/g;

/**
 * Writes the positions in a line of the server as short as the rest of the dashboard does: 3182, 3440.
 */
export function plainly(text) {
  return text.replace(POSITION, (_, x, y, plane) => `(${x}, ${y}${plane === '0' ? '' : `, ${plane}`})`);
}

/**
 * Finds where a bot was when its trip failed, from the reason that the server gives. Undefined if it does not say.
 */
export function startOf(reason) {
  const [, x, y, plane] = /\bfrom Position\{x=(\d+), y=(\d+), z=(\d+)}/.exec(reason) ?? [];
  return x === undefined ? undefined : {x: Number(x), y: Number(y), plane: Number(plane)};
}

/**
 * Finds the place of a map from which some tiles can be seen, as `MapView` takes it.
 *
 * @param tiles The tiles, at least one.
 * @param width The size of the map in pixels.
 * @param height The size of the map in pixels.
 * @param closest The most pixels along the side of a tile.
 */
export function placeAround(tiles, width, height, closest) {
  const xs = tiles.map(({x}) => x);
  const ys = tiles.map(({y}) => y);
  const [left, right, bottom, top] = [Math.min(...xs), Math.max(...xs) + 1, Math.min(...ys), Math.max(...ys) + 1];
  return {
    x: (left + right) / 2,
    y: (bottom + top) / 2,
    // The marks at the edges need some room.
    zoom: Math.min(closest, 0.85 * Math.min(width / (right - left), height / (top - bottom))),
  };
}

/**
 * Finds the place on the way from one to another. What the map goes to moves in a straight line on the screen, instead
 * of leaving it while the map zooms.
 *
 * @param from The first place, with `x`, `y` and `zoom`.
 * @param to The last place.
 * @param part How much of the way is behind, from 0 to 1.
 */
export function placeBetween(from, to, part) {
  const zoom = from.zoom * (to.zoom / from.zoom) ** part;
  const moved = to.zoom >= from.zoom ? 1 - (1 - part) * from.zoom / zoom : part * to.zoom / zoom;
  return {x: from.x + (to.x - from.x) * moved, y: from.y + (to.y - from.y) * moved, zoom};
}

/**
 * Divides a rectangle into tiles whose areas are in proportion to some values, and that are as square as possible.
 *
 * @param values The values, all above 0, with the largest first.
 * @param width The width of the rectangle.
 * @param height The height of the rectangle.
 * @returns {{x: number, y: number, width: number, height: number}[]} The tile of each value, from the top left.
 */
export function tilesOf(values, width, height) {
  const scale = width * height / values.reduce((sum, value) => sum + value, 0);
  const areas = values.map(value => value * scale);
  const tiles = [];
  let [x, y, wide, high] = [0, 0, width, height];
  let next = 0;
  while (next < areas.length) {
    // A row of tiles stands along the shorter side of what is left, and takes more of them while that helps.
    const side = Math.min(wide, high);
    let end = next + 1;
    let sum = areas[next];
    while (end < areas.length
        && longest(areas[next], areas[end], sum + areas[end], side) <= longest(areas[next], areas[end - 1], sum, side)) {
      sum += areas[end++];
    }
    const depth = sum / side;
    let along = 0;
    for (; next < end; next++) {
      const length = areas[next] / depth;
      tiles.push(wide >= high ? {x, y: y + along, width: depth, height: length}
          : {x: x + along, y, width: length, height: depth});
      along += length;
    }
    if (wide >= high) {
      x += depth;
      wide -= depth;
    } else {
      y += depth;
      high -= depth;
    }
  }
  return tiles;
}

/**
 * Finds how many times longer than wide the worst tile of a row is.
 *
 * @param largest The largest area in the row.
 * @param smallest The smallest area in the row.
 * @param sum The area of the whole row.
 * @param side How long the row is.
 */
function longest(largest, smallest, sum, side) {
  return Math.max(side ** 2 * largest / sum ** 2, sum ** 2 / (side ** 2 * smallest));
}
