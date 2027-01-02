import {label, meterList, setText} from './dom.js';
import {number} from './format.js';

/**
 * How good a player killer is, and at what. It is hidden for bots that do not hunt players.
 */
export class PkPanel {

  #panel;

  #kind;

  #fights;

  #build;

  #areas;

  constructor(elements) {
    this.#panel = elements.getElementById('pk-panel');
    this.#kind = elements.getElementById('pk-kind');
    this.#fights = elements.getElementById('pk-fights');
    this.#build = elements.getElementById('pk-build');
    this.#areas = meterList(elements.getElementById('pk-areas'));
  }

  show({pk}) {
    this.#panel.hidden = pk === undefined;
    if (pk === undefined) {
      return;
    }
    const {skill} = pk;
    setText(this.#kind, skill === undefined ? 'Not known until it logs in' : `${label(skill.kind)}, ${percent(skill.level)}`);
    setText(this.#fights, skill === undefined ? '' : `${number(skill.fights)} ${skill.fights === 1 ? 'fight' : 'fights'}`);
    setText(this.#build, `${label(pk.build)}, fights with ${stylesOf(pk.styles)}, hunts for ${PURPOSES[pk.purpose] ?? label(pk.purpose)}`);
    this.#areas.show(metersOf(skill));
  }
}

const PURPOSES = {SKILL: 'a good fight', VALUE: 'loot', CLAN: 'its clan', GENERIC: 'whoever comes'};

const AREAS = {
  PRAYER: 'Prayer',
  SWITCHING: 'Gear switching',
  SPECIALS: 'Special attacks',
  FREEZING: 'Freezing',
  EATING: 'Eating',
  JUDGEMENT: 'Judgement',
};

/**
 * The bars of a skill's areas, none for a skill that is not known.
 */
export function metersOf(skill) {
  return (skill?.areas ?? []).map(({name, level}) =>
    ({name: AREAS[name] ?? label(name), value: level, maximum: 1, text: percent(level)}));
}

/**
 * The attack styles in words: MELEE_RANGED becomes melee and ranged.
 */
export function stylesOf(styles) {
  return styles === 'TRIBRID' ? 'melee, ranged and magic' : styles.toLowerCase().split('_').join(' and ');
}

function percent(level) {
  return `${Math.round(100 * level)}%`;
}
