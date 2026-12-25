/**
 * The most pixels a tile can take on each side.
 */
export const MAXIMUM_ZOOM = 32;

/**
 * How far from a marker the mouse or a finger still counts as on it, in pixels.
 */
const REACH = 12;
const TOUCH_REACH = 22;

/**
 * How far the mouse or a finger may move between pressing and letting go for it to be a click, in pixels.
 */
const CLICK_SLACK = 4;
const TOUCH_SLACK = 10;

/**
 * The least distance between two fingers that counts, in pixels. Fingers that meet would zoom out without end.
 */
const LEAST_SPREAD = 20;

/**
 * The least size of the outline around the tile that is pointed at, in pixels.
 */
const LEAST_OUTLINE = 6;

/**
 * How many tiles lie between the lines of the grid, which is the size of a region.
 */
const GRID = 64;

/**
 * A map on a canvas that can be dragged and zoomed, with the mouse, the keyboard or fingers. Positions are tiles, with
 * north up, and a tile's middle is half a tile from its position. Where there is no image, it shows a grid.
 */
export class MapView {

  #canvas;

  #context;

  #listener;

  #width = 0;

  #height = 0;

  /**
   * The position in the middle of the canvas, and the pixels along the side of a tile.
   */
  #place;

  /**
   * Whether the map shows everything because nobody moved it, so that it goes on doing so in another size.
   */
  #fitted = true;

  #scene = {bounds: undefined, images: [], markers: []};

  /**
   * Where the mouse is on the canvas, or undefined while it is elsewhere. A finger never points without pressing.
   */
  #pointer;

  /**
   * The position that a finger tapped last, or undefined.
   */
  #tapped;

  /**
   * Where the mouse with its button down or up to two fingers are on the canvas, by the id of their pointer.
   */
  #pressed = new Map();

  /**
   * Where the map or a marker on it was grabbed, while it is.
   */
  #grabbed;

  /**
   * What two fingers hold while they pinch: the position `between` them, and the zoom for each pixel of their distance
   * as `scale`.
   */
  #pinched;

  #frame;

  #sizes = new ResizeObserver(() => this.#resize());

  /**
   * Whether the mouse wheel zooms, and one finger drags the map up and down. A map on a page that scrolls has to leave
   * both alone.
   */
  wheel = true;

  /**
   * Whether two fingers zoom in on the middle of the map, like the buttons, instead of on what is between them. A map
   * that follows something stays on it that way.
   */
  steady = false;

  /**
   * @param canvas The canvas, whose size its styles set.
   * @param listener Has these methods: `hovered(markers, point)` with the markers under the pointer, which may be none,
   *     `clicked(markers, point, tapped)`, where `tapped` is whether it was a finger, and `moved()` when somebody moves
   *     the map. A map whose markers can be dragged also has `grabbed(marker)`, which returns what to tell about it:
   *     `pull(x, y)` with each position it is dragged to, and `drop()` when it is let go. If it returns undefined, the
   *     map is dragged instead. A map that outlines the tile under the mouse, or the one tapped last, has
   *     `pointed(tile)`, which gets its `x` and `y`, or undefined if there is none.
   */
  constructor(canvas, listener) {
    this.#canvas = canvas;
    this.#context = canvas.getContext('2d');
    this.#listener = listener;
    this.#sizes.observe(canvas);
    canvas.addEventListener('wheel', event => this.#wheel(event), {passive: false});
    canvas.addEventListener('pointerdown', event => this.#press(event));
    canvas.addEventListener('pointermove', event => this.#move(event));
    canvas.addEventListener('pointerup', event => this.#release(event));
    canvas.addEventListener('pointercancel', event => this.#release(event, true));
    canvas.addEventListener('pointerleave', event => {
      // A finger leaves whenever it is lifted, also while another one goes on.
      if (event.pointerType !== 'touch') {
        this.leave();
      }
    });
    canvas.addEventListener('keydown', event => this.#key(event));
    // Two fingers belong to the map, also where the page scrolls with one.
    for (const type of ['touchstart', 'touchmove']) {
      canvas.addEventListener(type, event => {
        if (event.targetTouches.length > 1 && event.cancelable) {
          event.preventDefault();
        }
      }, {passive: false});
    }
  }

  /**
   * Where the map is, for putting it back there later: the position in the middle and the pixels along the side of a
   * tile. Undefined while it shows everything.
   */
  get place() {
    return this.#fitted ? undefined : this.#place;
  }

  /**
   * The pixels along the side of a tile, or 0 before the map was drawn.
   */
  get zoomed() {
    return this.#place?.zoom ?? 0;
  }

  /**
   * Shows a part of the world.
   *
   * @param scene What to show. Its `bounds` are the tiles from `minX, minY` to `maxX, maxY` that the map stays on. Its
   *     `images` are drawn over each other, and each has an `image` that has loaded, its `bounds` and its `opacity`. Its
   *     `markers` each have the `x` and `y` of their tile and a function `draw(context, x, y, radius)`. One that is
   *     larger than the others has its own size as `reach`, in pixels from its middle. A function
   *     `under(context, pointOf)`, if there is one, draws below the markers, and `pointOf(x, y)` tells it where the
   *     middle of a tile is on the canvas. With `plain` there is no grid.
   * @param place Where to go, as {@link place} gave it, or undefined to see everything.
   */
  go(scene, place) {
    this.#scene = scene;
    this.#place = place;
    this.#fitted = place === undefined;
    this.#pinched = undefined;
    this.#tapped = undefined;
    this.redraw();
  }

  /**
   * Puts a tile in the middle, without reporting that the map moved.
   *
   * @param x The tile, which may be a fraction on the way from one to the next.
   * @param y The tile.
   * @param zoom The pixels along the side of a tile.
   */
  center(x, y, zoom) {
    this.#place = {x: x + 0.5, y: y + 0.5, zoom};
    this.#fitted = false;
    if (this.#grabbed) {
      // Somebody who starts to drag goes on from here.
      this.#grabbed.place = this.#place;
    }
    if (this.#pinched) {
      this.#pinch();
    }
    this.redraw();
  }

  /**
   * Ends everything that would go on after the canvas is gone.
   */
  close() {
    this.#sizes.disconnect();
    cancelAnimationFrame(this.#frame);
  }

  /**
   * Changes what is shown without moving the map.
   *
   * @param scene As for {@link go}.
   */
  update(scene) {
    this.#scene = scene;
    this.redraw();
  }

  /**
   * Shows everything.
   */
  fit() {
    this.#place = undefined;
    this.#fitted = true;
    this.#pinched = undefined;
    this.#moved();
  }

  /**
   * Zooms in on the middle, or out of it with a factor below 1.
   */
  zoom(factor) {
    this.#zoomAt(factor, {x: this.#width / 2, y: this.#height / 2});
  }

  /**
   * Forgets the mouse and the fingers, for when the map is hidden from under them.
   */
  leave() {
    this.#pointer = undefined;
    this.#tapped = undefined;
    this.#pressed.clear();
    this.#pinched = undefined;
    this.#letGo();
  }

  redraw() {
    this.#frame ??= requestAnimationFrame(() => {
      this.#frame = undefined;
      this.#draw();
    });
  }

  #resize() {
    this.#width = this.#canvas.clientWidth;
    this.#height = this.#canvas.clientHeight;
    if (this.#fitted) {
      this.#place = undefined;
    }
    this.#draw();
  }

  /**
   * Gives the canvas a pixel for each one on the screen. That also changes without a resize, when the window moves to
   * a monitor with another scale. Setting the size clears the canvas, so this is part of drawing it.
   */
  #fitPixels() {
    const width = Math.round(this.#width * devicePixelRatio);
    const height = Math.round(this.#height * devicePixelRatio);
    if (this.#canvas.width !== width || this.#canvas.height !== height) {
      this.#canvas.width = width;
      this.#canvas.height = height;
    }
  }

  #draw() {
    const {bounds, images, markers, under, plain} = this.#scene;
    if (!bounds || this.#width === 0 || this.#height === 0) {
      return;
    }
    this.#place ??= this.#everything(bounds);
    this.#fitPixels();
    const context = this.#context;
    context.setTransform(devicePixelRatio, 0, 0, devicePixelRatio, 0, 0);
    context.clearRect(0, 0, this.#width, this.#height);
    if (!plain) {
      this.#drawGrid();
    }
    const {zoom} = this.#place;
    for (const {image, bounds: {minX, minY, maxX, maxY}, opacity} of images) {
      const {x, y} = this.#pointOf(minX, maxY + 1);
      const width = (maxX - minX + 1) * zoom;
      context.globalAlpha = opacity;
      // Tiles stay sharp once they are larger than in the image.
      context.imageSmoothingEnabled = width * devicePixelRatio < image.naturalWidth;
      context.imageSmoothingQuality = 'high';
      context.drawImage(image, x, y, width, (maxY - minY + 1) * zoom);
    }
    context.globalAlpha = 1;
    if (under) {
      context.save();
      under(context, (x, y) => this.#pointOf(x + 0.5, y + 0.5));
      context.restore();
    }
    if (this.#listener.pointed) {
      this.#outline(this.#pointedTile);
    }
    const radius = this.#radius;
    for (const marker of markers) {
      const {x, y} = this.#pointOf(marker.x + 0.5, marker.y + 0.5);
      const size = Math.max(radius, marker.reach ?? 0);
      if (x > -size && y > -size && x < this.#width + size && y < this.#height + size) {
        marker.draw(context, x, y, radius);
      }
    }
    this.#hover();
  }

  #drawGrid() {
    const context = this.#context;
    const first = this.#tileAt({x: 0, y: this.#height});
    const last = this.#tileAt({x: this.#width, y: 0});
    let step = GRID;
    while (step * this.#place.zoom < 24) {
      step *= 2;
    }
    context.beginPath();
    for (let x = Math.ceil(first.x / step) * step; x <= last.x; x += step) {
      const left = Math.round(this.#pointOf(x, 0).x) + 0.5;
      context.moveTo(left, 0);
      context.lineTo(left, this.#height);
    }
    for (let y = Math.ceil(first.y / step) * step; y <= last.y; y += step) {
      const top = Math.round(this.#pointOf(0, y).y) + 0.5;
      context.moveTo(0, top);
      context.lineTo(this.#width, top);
    }
    context.strokeStyle = '#303030';
    context.lineWidth = 1;
    context.stroke();
  }

  /**
   * Draws a white line with a dark edge around a tile, if there is one.
   */
  #outline(tile) {
    if (!tile) {
      return;
    }
    const context = this.#context;
    const {x, y} = this.#pointOf(tile.x + 0.5, tile.y + 0.5);
    const size = Math.max(LEAST_OUTLINE, this.#place.zoom);
    for (const [style, width] of [['#0b0b0b', 3], ['#ffffff', 1]]) {
      context.strokeStyle = style;
      context.lineWidth = width;
      context.strokeRect(x - size / 2, y - size / 2, size, size);
    }
  }

  /**
   * The tile under the mouse, or else the one tapped last. Undefined if there is none or it is not on the map.
   */
  get #pointedTile() {
    const position = this.#pointer && this.#place ? this.#tileAt(this.#pointer) : this.#tapped;
    if (!position) {
      return undefined;
    }
    const {minX, minY, maxX, maxY} = this.#scene.bounds;
    const x = Math.floor(position.x);
    const y = Math.floor(position.y);
    return x >= minX && y >= minY && x <= maxX && y <= maxY ? {x, y} : undefined;
  }

  get #radius() {
    return Math.min(9, Math.max(5, this.#place.zoom * 0.45));
  }

  #everything({minX, minY, maxX, maxY}) {
    const width = maxX - minX + 1;
    const height = maxY - minY + 1;
    return {
      x: minX + width / 2,
      y: minY + height / 2,
      zoom: Math.min(MAXIMUM_ZOOM, 0.97 * Math.min(this.#width / width, this.#height / height)),
    };
  }

  #pointOf(x, y) {
    const place = this.#place;
    return {x: this.#width / 2 + (x - place.x) * place.zoom, y: this.#height / 2 - (y - place.y) * place.zoom};
  }

  #tileAt(point) {
    const {x, y, zoom} = this.#place;
    return {x: x + (point.x - this.#width / 2) / zoom, y: y - (point.y - this.#height / 2) / zoom};
  }

  /**
   * Zooms while the tile at a point stays where it is.
   */
  #zoomAt(factor, point) {
    if (this.#place) {
      this.#bring(this.#tileAt(point), point, this.#place.zoom * factor);
    }
  }

  /**
   * Moves the map so that a position is at a point of the canvas.
   *
   * @param position The position.
   * @param point The point.
   * @param wanted The pixels along the side of a tile, as far as the map can be zoomed.
   */
  #bring(position, point, wanted) {
    const least = this.#everything(this.#scene.bounds).zoom / 2;
    const zoom = Math.min(MAXIMUM_ZOOM, Math.max(least, wanted));
    this.#goTo(position.x - (point.x - this.#width / 2) / zoom, position.y + (point.y - this.#height / 2) / zoom, zoom);
  }

  #goTo(x, y, zoom) {
    const {minX, minY, maxX, maxY} = this.#scene.bounds;
    this.#place = {x: Math.min(maxX + 1, Math.max(minX, x)), y: Math.min(maxY + 1, Math.max(minY, y)), zoom};
    this.#fitted = false;
    this.#moved();
  }

  #moved() {
    this.#listener.moved();
    this.redraw();
  }

  #wheel(event) {
    if (!this.wheel) {
      return;
    }
    event.preventDefault();
    const delta = event.deltaMode === WheelEvent.DOM_DELTA_PIXEL ? event.deltaY : event.deltaY * 33;
    this.#zoomAt(2 ** (Math.max(-200, Math.min(200, -delta)) / 200), {x: event.offsetX, y: event.offsetY});
  }

  #press(event) {
    const pulling = this.#grabbed?.hold && this.#grabbed.dragged;
    if (event.button !== 0 || !this.#place || this.#pressed.size === 2 || pulling) {
      return;
    }
    const point = {x: event.offsetX, y: event.offsetY};
    this.#canvas.setPointerCapture(event.pointerId);
    this.#pressed.set(event.pointerId, point);
    if (this.#pressed.size === 2) {
      this.#letGo();
      this.#pinch();
      return;
    }
    const [marker] = this.#markersAt(point, reachOf(event));
    const tile = this.#tileAt(point);
    this.#grabbed = {
      id: event.pointerId,
      point,
      place: this.#place,
      dragged: false,
      // The marker keeps its distance to the pointer, so that it does not jump.
      offset: marker && {x: marker.x - tile.x, y: marker.y - tile.y},
      hold: marker && this.#listener.grabbed?.(marker),
    };
  }

  /**
   * Takes hold of the map with two fingers, where it is now.
   */
  #pinch() {
    const {middle, distance} = this.#spread;
    this.#pinched = {between: this.#tileAt(middle), scale: this.#place.zoom / distance};
  }

  /**
   * The point that two fingers zoom in on, and their distance.
   */
  get #spread() {
    const [one, other] = this.#pressed.values();
    return {
      middle: this.steady ? {x: this.#width / 2, y: this.#height / 2}
          : {x: (one.x + other.x) / 2, y: (one.y + other.y) / 2},
      distance: Math.max(LEAST_SPREAD, Math.hypot(one.x - other.x, one.y - other.y)),
    };
  }

  #move(event) {
    const point = {x: event.offsetX, y: event.offsetY};
    if (this.#pressed.has(event.pointerId)) {
      this.#pressed.set(event.pointerId, point);
    }
    if (this.#pinched) {
      const {middle, distance} = this.#spread;
      this.#bring(this.#pinched.between, middle, distance * this.#pinched.scale);
      return;
    }
    const grabbed = this.#grabbed;
    if (grabbed && grabbed.id !== event.pointerId) {
      return;
    }
    const touches = event.pointerType === 'touch';
    if (!touches) {
      this.#pointer = point;
    }
    if (!grabbed) {
      this.#hover();
      if (this.#listener.pointed) {
        this.redraw();
      }
      return;
    }
    const right = point.x - grabbed.point.x;
    const down = point.y - grabbed.point.y;
    if (!grabbed.dragged && Math.hypot(right, down) <= (touches ? TOUCH_SLACK : CLICK_SLACK)) {
      return;
    }
    if (!grabbed.dragged && touches && !this.wheel && Math.abs(down) > Math.abs(right)) {
      // The browser is about to scroll the page with this finger.
      return;
    }
    grabbed.dragged = true;
    this.#canvas.classList.add('dragged');
    if (grabbed.hold) {
      if (!this.#place) {
        // The next frame decides where the map is.
        return;
      }
      const tile = this.#tileAt(point);
      grabbed.hold.pull(tile.x + grabbed.offset.x, tile.y + grabbed.offset.y);
      return;
    }
    const {x, y, zoom} = grabbed.place;
    this.#goTo(x - right / zoom, y + down / zoom, zoom);
  }

  /**
   * @param event Tells which pointer was let go.
   * @param cancelled Whether the browser took it away, to scroll the page for example, so that it is no click.
   */
  #release(event, cancelled = false) {
    if (!this.#pressed.delete(event.pointerId)) {
      return;
    }
    if (this.#pinched) {
      // The finger that stays goes on dragging.
      const [[id, point]] = this.#pressed;
      this.#pinched = undefined;
      this.#grabbed = {id, point, place: this.#place, dragged: true};
      return;
    }
    const grabbed = this.#grabbed;
    this.#letGo();
    if (!grabbed || grabbed.dragged || cancelled || !this.#place) {
      return;
    }
    const tapped = event.pointerType === 'touch';
    if (tapped) {
      this.#pointer = undefined;
      this.#tapped = this.#tileAt(grabbed.point);
    }
    this.#listener.clicked(this.#markersAt(grabbed.point, reachOf(event)), grabbed.point, tapped);
  }

  #letGo() {
    const hold = this.#grabbed?.hold;
    this.#grabbed = undefined;
    hold?.drop();
    this.#canvas.classList.remove('dragged');
    this.redraw();
  }

  #key(event) {
    if (event.ctrlKey || event.altKey || event.metaKey || !this.#place) {
      return;
    }
    const {x, y, zoom} = this.#place;
    const step = 80 / zoom;
    const actions = {
      ArrowLeft: () => this.#goTo(x - step, y, zoom),
      ArrowRight: () => this.#goTo(x + step, y, zoom),
      ArrowUp: () => this.#goTo(x, y + step, zoom),
      ArrowDown: () => this.#goTo(x, y - step, zoom),
      '+': () => this.zoom(1.5),
      '=': () => this.zoom(1.5),
      '-': () => this.zoom(1 / 1.5),
      0: () => this.fit(),
    };
    if (Object.hasOwn(actions, event.key)) {
      event.preventDefault();
      actions[event.key]();
    }
  }

  /**
   * Reports what is under the pointer, which also changes when a marker moves.
   */
  #hover() {
    const point = this.#pointer;
    const markers = point && this.#place && !this.#grabbed ? this.#markersAt(point) : [];
    this.#canvas.classList.toggle('over', markers.length > 0);
    this.#listener.hovered(markers, point);
    this.#listener.pointed?.(this.#pointedTile);
  }

  /**
   * Finds the marker nearest to a point, and every other one on the same tile. A marker may be between two tiles.
   *
   * @param point The point.
   * @param reach How far away the marker may be, in pixels, unless it is larger.
   */
  #markersAt(point, reach = REACH) {
    let nearest;
    let least = Infinity;
    for (const marker of this.#scene.markers) {
      const {x, y} = this.#pointOf(marker.x + 0.5, marker.y + 0.5);
      const distance = Math.hypot(x - point.x, y - point.y);
      if (distance <= least && distance <= Math.max(reach, marker.reach ?? 0)) {
        nearest = marker;
        least = distance;
      }
    }
    const tile = ({x, y}) => `${Math.round(x)} ${Math.round(y)}`;
    return nearest ? this.#scene.markers.filter(marker => tile(marker) === tile(nearest)) : [];
  }
}

function reachOf({pointerType}) {
  return pointerType === 'touch' ? TOUCH_REACH : REACH;
}
