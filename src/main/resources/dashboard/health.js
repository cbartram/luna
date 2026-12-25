import {Crowd, Loops} from './crowd.js';
import {setText} from './dom.js';
import {duration, number} from './format.js';
import {Hotspots} from './hotspots.js';
import {InsightPage} from './insight.js';
import {Scripts} from './scripts.js';

const REFRESH_SECONDS = 15;

/**
 * What goes wrong with the bots: how many of them do nothing, scripts that start over and over, a map of where bots stand
 * still and trips fail, and the scripts that have trouble.
 */
export class HealthPage extends InsightPage {

  #crowd = new Crowd(selector => this.find(selector), bot => this.#hotspots.choose(bot));

  #loops = new Loops(selector => this.find(selector));

  #hotspots = new Hotspots(selector => this.find(selector), () => this.refresh());

  #scripts = new Scripts(selector => this.find(selector), () => this.refresh(), bot => this.#hotspots.choose(bot));

  constructor(signedOut) {
    super('health', REFRESH_SECONDS, signedOut);
  }

  get route() {
    return '/api/bot-health';
  }

  get state() {
    return {...this.#hotspots.state, ...this.#scripts.state};
  }

  set state(state) {
    this.#hotspots.state = state;
    this.#scripts.state = state;
  }

  show(asked) {
    this.#hotspots.open();
    super.show(asked);
  }

  hide() {
    super.hide();
    this.#hotspots.close();
  }

  render() {
    const {time, since, bots, missedLines, standingInAll} = this.answer;
    setText(this.find('#health-summary'), `${number(standingInAll)} of ${number(bots)} bots stand still`);
    setText(this.find('#health-since'), `Counts are for the last ${duration(Math.min(time - since, 86_400_000))}.`
        + (missedLines > 0 ? ` ${number(missedLines)} log lines were gone before they could be read.` : ''));
    this.#crowd.show(this.answer);
    this.#loops.show(this.answer);
    this.#hotspots.show(this.answer);
    this.#scripts.show(this.answer);
  }
}
