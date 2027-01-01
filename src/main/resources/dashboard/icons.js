import {create} from './dom.js';

/**
 * The names of the skills by their id, which is also their order on the sheet of icons.
 */
export const SKILLS = [
  'Attack', 'Defence', 'Strength', 'Hitpoints', 'Ranged', 'Prayer', 'Magic',
  'Cooking', 'Woodcutting', 'Fletching', 'Fishing', 'Firemaking', 'Crafting', 'Smithing',
  'Mining', 'Herblore', 'Agility', 'Thieving', 'Slayer', 'Farming', 'Runecrafting',
];

/**
 * The skills whose icons are nearly black, so that they need a light outline on the dark pages.
 */
const DARK = ['Agility', 'Thieving'];

/**
 * The server's list of what it takes to ask for icons. It is undefined until the server has answered, and null if it
 * refused.
 */
let listing;

/**
 * The address of the sheet with the icons of the skills, or undefined while it is not there.
 */
let sheet;

/**
 * The answer that is on its way, if any.
 */
let asking;

/**
 * Asks the server for its list and the sheet with the skills.
 *
 * @param again Whether to ask although there was an answer before. A server with another game cache draws other icons,
 * and no longer has those of the old list. It also refuses to answer once the session has ended.
 * @returns {Promise<boolean>} Whether icons that were shown before have to be shown again.
 */
export async function loadIcons(again) {
  if (listing !== undefined && !again) {
    return false;
  }
  asking ??= askForList().finally(() => asking = undefined);
  return asking;
}

/**
 * @returns {Promise<boolean>} Whether there is something new.
 */
async function askForList() {
  let answer;
  try {
    const response = await fetch('/api/icons');
    answer = response.ok ? await response.json() : null;
  } catch {
    return false;
  }
  if (answer === null && listing) {
    return false;
  }
  const before = [JSON.stringify(listing), sheet];
  listing = answer;
  const address = listing?.skills && `/api/icons/${listing.skills.file}`;
  if (address !== sheet) {
    sheet = address && await loads(address) ? address : undefined;
  }
  return JSON.stringify(listing) !== before[0] || sheet !== before[1];
}

/**
 * Finds out whether there is an image at an address.
 */
function loads(address) {
  return new Promise(done => {
    const image = create('img');
    image.addEventListener('load', () => done(true));
    image.addEventListener('error', () => done(false));
    image.src = address;
  });
}

/**
 * The picture of an item, drawn by the server from the game cache.
 */
export class ItemIcon {

  element = create('img', {className: 'icon', width: 32, height: 32, alt: ''});

  #address;

  #item;

  constructor() {
    this.element.addEventListener('error', () => this.#tryAgain());
  }

  /**
   * Shows an item. Without a picture of it, the element gets the class `missing` and something else should name it.
   *
   * @param item Its `id` and `amount`, since some items look different in larger stacks, or undefined for nothing.
   * @param name What the picture stands for, if nothing beside it says so.
   */
  show(item, name = '') {
    this.#item = item;
    const address = item && listing ? addressOfItem(item) : undefined;
    this.element.hidden = address === undefined;
    this.element.alt = name;
    if (address === this.#address && address !== undefined) {
      return;
    }
    this.#address = address;
    this.#showMissing(item !== undefined && listing === null);
    if (address === undefined) {
      this.element.removeAttribute('src');
    } else {
      this.element.src = address;
    }
  }

  /**
   * Asks for the picture once more if the server has another list by now, as after an update while the page was open.
   */
  async #tryAgain() {
    this.#showMissing(true);
    await loadIcons(true);
    if (this.#item && listing && addressOfItem(this.#item) !== this.#address) {
      this.show(this.#item, this.element.alt);
    }
  }

  #showMissing(missing) {
    this.element.classList.toggle('missing', missing);
  }
}

function addressOfItem({id, amount}) {
  const stack = listing.stacks[id]?.findLast(stack => stack.amount <= amount);
  return `/api/icons/${stack?.item ?? id}-${listing.version}.png`;
}

/**
 * The picture of an NPC, drawn by the server from the game cache.
 */
export class NpcIcon {

  /**
   * Whether the picture that was asked for last is not there.
   */
  #failed = false;

  #id;

  // It is only asked for once it is about to be seen, because a list can have hundreds.
  element = create('img', {className: 'boss-icon', loading: 'lazy', width: 128, height: 128, alt: '', hidden: true});

  constructor() {
    this.element.addEventListener('error', () => this.#tryAgain());
  }

  /**
   * Shows an NPC. Without a picture of it there is nothing, so something else should name it.
   *
   * @param id The id of the NPC, or undefined for nothing.
   */
  show(id) {
    this.#id = id;
    this.#update();
  }

  #update() {
    if (this.#id === undefined || !listing?.npcs) {
      this.element.hidden = true;
      return;
    }
    const address = `/api/icons/npc-${this.#id}-${listing.npcs.version}.png`;
    if (this.element.getAttribute('src') !== address) {
      this.#failed = false;
      this.element.src = address;
    }
    this.element.hidden = this.#failed;
  }

  /**
   * As for an {@link ItemIcon}.
   */
  async #tryAgain() {
    this.#failed = true;
    this.element.hidden = true;
    await loadIcons(true);
    this.#update();
  }
}

/**
 * The picture of a boss.
 */
export class BossIcon extends NpcIcon {

  /**
   * @param name The name of the boss in the game.
   */
  show(name) {
    // The game is not consistent about capital letters.
    super.show(Object.entries(listing?.npcs?.bosses ?? {})
        .find(([boss]) => boss.toLowerCase() === name.toLowerCase())?.[1]);
  }
}

/**
 * The icon of a skill from the game's skills tab.
 */
export class SkillIcon {

  element = create('span', {className: 'skill-icon', hidden: true});

  /**
   * Shows a skill. Without a picture of it, the element gets the class `missing` and something else should name it.
   *
   * @param skill The skill's name, or undefined for nothing.
   * @param text What the picture stands for, if nothing beside it says so.
   */
  show(skill, text = '') {
    const place = SKILLS.indexOf(skill);
    const drawn = sheet !== undefined && place >= 0;
    const {element} = this;
    element.hidden = skill === undefined;
    element.classList.toggle('missing', !drawn);
    element.classList.toggle('dark', DARK.includes(skill));
    element.role = text === '' ? 'presentation' : 'img';
    element.ariaLabel = text === '' ? null : text;
    element.style.backgroundImage = drawn ? `url("${sheet}")` : '';
    element.style.backgroundPositionX = drawn ? `${-place * listing.skills.size}px` : '';
  }
}
