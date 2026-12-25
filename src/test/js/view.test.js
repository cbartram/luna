import assert from 'node:assert/strict';
import {beforeEach, test} from 'node:test';
import {MapView} from '../../main/resources/dashboard/view.js';

const WIDTH = 400;
const HEIGHT = 300;

/**
 * A square of 1,000 tiles, so that the whole map takes 0.291 pixels for a tile.
 */
const BOUNDS = {minX: 2000, minY: 3000, maxX: 2999, maxY: 3999};

let frames = [];
let resized;

globalThis.devicePixelRatio = 1;
globalThis.requestAnimationFrame = callback => frames.push(callback);
globalThis.cancelAnimationFrame = () => {};
globalThis.ResizeObserver = class {
  constructor(callback) {
    resized = callback;
  }

  observe() {}
};

/**
 * Stands in for the canvas of a page: it takes events, and whatever is drawn on it is lost.
 */
class FakeCanvas {

  clientWidth = WIDTH;

  clientHeight = HEIGHT;

  classList = new Set();

  #listeners = new Map();

  constructor() {
    this.classList.remove = this.classList.delete;
    this.classList.toggle = () => {};
  }

  getContext() {
    return new Proxy({}, {get: () => () => {}, set: () => true});
  }

  setPointerCapture() {}

  addEventListener(type, listener) {
    this.#listeners.set(type, listener);
  }

  send(type, id, x, y, pointerType = 'touch') {
    this.#listeners.get(type)({pointerId: id, offsetX: x, offsetY: y, pointerType, button: 0});
  }
}

function draw() {
  const due = frames;
  frames = [];
  due.forEach(callback => callback());
}

let canvas;
let view;
let clicks;
let pointed;
let held;

/**
 * Shows the map with tile 2500, 3500 in the middle and 4 pixels for a tile.
 */
function open({markers = [], grabbed} = {}) {
  canvas = new FakeCanvas();
  clicks = [];
  pointed = undefined;
  view = new MapView(canvas, {
    hovered: () => {},
    clicked: (at, point, tapped) => clicks.push({markers: at, point, tapped}),
    moved: () => {},
    pointed: tile => pointed = tile,
    grabbed,
  });
  resized();
  view.go({bounds: BOUNDS, images: [], markers, plain: true}, {x: 2500, y: 3500, zoom: 4});
  draw();
}

/**
 * Finds the position at a point of the canvas from where the map is.
 */
function at(x, y) {
  const {place} = view;
  return {x: place.x + (x - WIDTH / 2) / place.zoom, y: place.y - (y - HEIGHT / 2) / place.zoom};
}

function assertNear(actual, expected) {
  assert.ok(Math.hypot(actual.x - expected.x, actual.y - expected.y) < 1e-6,
      `${JSON.stringify(actual)} instead of ${JSON.stringify(expected)}`);
}

beforeEach(() => open());

test('the mouse points at the tile under it', () => {
  canvas.send('pointermove', 1, 200, 149, 'mouse');
  assert.deepEqual(pointed, {x: 2500, y: 3500});
  canvas.send('pointermove', 1, 199, 151, 'mouse');
  assert.deepEqual(pointed, {x: 2499, y: 3499});

  canvas.send('pointerleave', 1, 0, 0, 'mouse');
  draw();
  assert.equal(pointed, undefined);
});

test('nothing beside the map is pointed at', () => {
  view.go({bounds: BOUNDS, images: [], markers: [], plain: true}, {x: 2000, y: 3000, zoom: 4});
  draw();
  canvas.send('pointermove', 1, 200, 149, 'mouse');
  assert.deepEqual(pointed, {x: 2000, y: 3000});
  canvas.send('pointermove', 1, 199, 149, 'mouse');
  assert.equal(pointed, undefined);
  canvas.send('pointermove', 1, 200, 151, 'mouse');
  assert.equal(pointed, undefined);
});

test('a tap points at its tile until the map shows something else', () => {
  canvas.send('pointerdown', 1, 240, 100);
  canvas.send('pointermove', 1, 246, 104);
  canvas.send('pointerup', 1, 246, 104);
  canvas.send('pointerleave', 1, 246, 104);
  draw();
  assert.deepEqual(pointed, {x: 2510, y: 3512});
  assert.deepEqual(clicks, [{markers: [], point: {x: 240, y: 100}, tapped: true}]);

  view.go({bounds: BOUNDS, images: [], markers: [], plain: true}, {x: 2500, y: 3500, zoom: 4});
  draw();
  assert.equal(pointed, undefined);
});

test('a finger reaches farther than the mouse', () => {
  const marker = {x: 2500, y: 3500, draw: () => {}};
  open({markers: [marker]});
  for (const pointerType of ['mouse', 'touch']) {
    canvas.send('pointerdown', 1, 220, 148, pointerType);
    canvas.send('pointerup', 1, 220, 148, pointerType);
  }
  assert.deepEqual(clicks.map(({markers, tapped}) => [markers.length, tapped]), [[0, false], [1, true]]);
});

test('one finger drags the map', () => {
  const before = at(100, 100);
  canvas.send('pointerdown', 1, 100, 100);
  canvas.send('pointermove', 1, 160, 70);
  assertNear(at(160, 70), before);
  canvas.send('pointerup', 1, 160, 70);
  assert.deepEqual(clicks, []);
});

test('two fingers zoom and move what is between them', () => {
  const between = at(150, 100);
  canvas.send('pointerdown', 1, 130, 100);
  canvas.send('pointerdown', 2, 170, 100);
  canvas.send('pointermove', 1, 110, 100);
  canvas.send('pointermove', 2, 190, 100);
  assert.equal(view.place.zoom, 8);
  assertNear(at(150, 100), between);

  canvas.send('pointermove', 1, 140, 150);
  canvas.send('pointermove', 2, 220, 150);
  assert.equal(view.place.zoom, 8);
  assertNear(at(180, 150), between);
});

test('two fingers leave the middle of a steady map alone', () => {
  view.steady = true;
  canvas.send('pointerdown', 1, 30, 40);
  canvas.send('pointerdown', 2, 70, 40);
  canvas.send('pointermove', 2, 110, 60);
  assert.ok(view.place.zoom > 8);
  assert.deepEqual([view.place.x, view.place.y], [2500, 3500]);
});

test('a finger that scrolls the page does not move a map without the wheel', () => {
  view.wheel = false;
  const {place} = view;
  canvas.send('pointerdown', 1, 100, 100);
  canvas.send('pointermove', 1, 104, 80);
  canvas.send('pointercancel', 1, 104, 80);
  assert.deepEqual(view.place, place);

  const before = at(100, 100);
  canvas.send('pointerdown', 2, 100, 100);
  canvas.send('pointermove', 2, 130, 105);
  canvas.send('pointermove', 2, 140, 160);
  assertNear(at(140, 160), before);
});

test('fingers that meet zoom out no farther than the map goes', () => {
  canvas.send('pointerdown', 1, 100, 100);
  canvas.send('pointerdown', 2, 300, 100);
  canvas.send('pointermove', 1, 200, 100);
  canvas.send('pointermove', 2, 200, 100);
  assert.ok(view.place.zoom > 0.1 && Number.isFinite(view.place.x + view.place.y), JSON.stringify(view.place));
});

test('the finger that stays goes on dragging, and neither is a tap', () => {
  canvas.send('pointerdown', 1, 130, 100);
  canvas.send('pointerdown', 2, 170, 100);
  canvas.send('pointermove', 2, 250, 180);
  canvas.send('pointerup', 1, 130, 100);
  canvas.send('pointerleave', 1, 130, 100);
  const before = at(250, 180);
  const {zoom} = view.place;
  canvas.send('pointermove', 2, 220, 200);
  assertNear(at(220, 200), before);
  assert.equal(view.place.zoom, zoom);
  canvas.send('pointerup', 2, 220, 200);
  draw();
  assert.deepEqual(clicks, []);
  assert.equal(pointed, undefined);
});

test('a finger that the browser takes to scroll is no tap', () => {
  canvas.send('pointerdown', 1, 100, 100);
  canvas.send('pointercancel', 1, 100, 100);
  assert.deepEqual(clicks, []);

  const before = at(120, 120);
  canvas.send('pointerdown', 2, 120, 120);
  canvas.send('pointermove', 2, 180, 90);
  assertNear(at(180, 90), before);
});

test('a map that moves by itself takes the fingers along', () => {
  canvas.send('pointerdown', 1, 130, 100);
  canvas.send('pointerdown', 2, 170, 100);
  view.center(2700, 3700, 4);
  const between = at(150, 100);
  canvas.send('pointermove', 2, 210, 100);
  assertNear(at(170, 100), between);
});

test('showing everything ends a pinch', () => {
  canvas.send('pointerdown', 1, 130, 100);
  canvas.send('pointerdown', 2, 170, 100);
  view.fit();
  canvas.send('pointermove', 2, 250, 100);
  draw();
  assert.equal(view.place, undefined);
  canvas.send('pointerup', 1, 130, 100);
  canvas.send('pointermove', 2, 260, 100);
  canvas.send('pointerup', 2, 260, 100);
  assert.equal(view.place, undefined);
  assert.deepEqual(clicks, []);
});

test('a second finger does not disturb a marker that is dragged', () => {
  const marker = {x: 2500, y: 3500, draw: () => {}};
  held = [];
  open({markers: [marker], grabbed: () => ({pull: (x, y) => held.push([x, y]), drop: () => held.push('dropped')})});
  const {place} = view;
  canvas.send('pointerdown', 1, 202, 148);
  canvas.send('pointermove', 1, 242, 148);
  canvas.send('pointerdown', 2, 50, 50);
  canvas.send('pointermove', 2, 90, 50);
  canvas.send('pointermove', 1, 282, 148);
  canvas.send('pointerup', 1, 282, 148);
  assert.deepEqual(held, [[2510, 3500], [2520, 3500], 'dropped']);
  assert.deepEqual(view.place, place);
});

test('a large marker is hit at its edge, and a small one on it first', () => {
  const large = {x: 2500, y: 3500, reach: 40, draw: () => {}};
  const small = {x: 2505, y: 3500, draw: () => {}};
  open({markers: [large, small]});
  for (const x of [165, 223, 245]) {
    canvas.send('pointerdown', 1, x, 148, 'mouse');
    canvas.send('pointerup', 1, x, 148, 'mouse');
  }
  assert.deepEqual(clicks.map(({markers}) => markers), [[large], [small], []]);
});
