import assert from 'node:assert/strict';
import {beforeEach, test} from 'node:test';

// A page with nothing but images, each of which loads or fails at once.
let version;

globalThis.document = {
  createElement: () => {
    const listeners = {};
    return {
      classList: {toggle: () => {}},
      addEventListener: (name, listener) => listeners[name] = listener,
      append: () => {},
      removeAttribute: () => {},
      getAttribute() {
        return this.address;
      },
      set src(address) {
        this.address = address;
        listeners[address.includes(version) ? 'load' : 'error']?.();
      },
    };
  },
};

const {ItemIcon, NpcIcon, loadIcons} = await import('../../main/resources/dashboard/icons.js');

const listing = version => ({version, stacks: {8127: [{amount: 2, item: 8199}]}, skills: {file: `skills-${version}.png`},
  npcs: {version, bosses: {}}});

let asked;

/**
 * Lets the server answer with a list, or refuse.
 */
function answerWith(list) {
  version = list?.version ?? version;
  globalThis.fetch = async () => {
    asked++;
    return {ok: list !== null, json: async () => list};
  };
}

const addressOf = item => {
  const icon = new ItemIcon();
  icon.show(item);
  return icon.element.address;
};

beforeEach(() => asked = 0);

test('an open page follows a server with another cache', async () => {
  answerWith(listing('aaaaaaaa'));
  assert.equal(await loadIcons(true), true);
  assert.equal(addressOf({id: 8121, amount: 1}), '/api/icons/8121-aaaaaaaa.png');

  answerWith(listing('bbbbbbbb'));
  assert.equal(await loadIcons(false), false);
  assert.equal(asked, 1);
  assert.equal(await loadIcons(true), true);
  assert.equal(addressOf({id: 8121, amount: 1}), '/api/icons/8121-bbbbbbbb.png');
  assert.equal(await loadIcons(true), false, 'nothing is new');
});

test('a larger stack has its own picture', async () => {
  answerWith(listing('cccccccc'));
  await loadIcons(true);
  assert.equal(addressOf({id: 8127, amount: 1}), '/api/icons/8127-cccccccc.png');
  assert.equal(addressOf({id: 8127, amount: 22}), '/api/icons/8199-cccccccc.png');
});

test('a refusal keeps the last list', async () => {
  answerWith(listing('dddddddd'));
  await loadIcons(true);
  answerWith(null);
  assert.equal(await loadIcons(true), false);
  assert.equal(addressOf({id: 8121, amount: 1}), '/api/icons/8121-dddddddd.png');
});

test('a picture that is gone is asked for by the new list', async () => {
  answerWith(listing('eeeeeeee'));
  await loadIcons(true);
  answerWith(listing('ffffffff'));
  const [item, npc] = [new ItemIcon(), new NpcIcon()];
  item.show({id: 8121, amount: 1});
  npc.show(3340);
  await new Promise(done => setTimeout(done, 20));
  assert.equal(item.element.address, '/api/icons/8121-ffffffff.png');
  assert.equal(npc.element.address, '/api/icons/npc-3340-ffffffff.png');
  assert.equal(npc.element.hidden, false);
  assert.equal(asked, 2, 'both share a question');
});

test('a picture that never existed is asked for once', async () => {
  answerWith(listing('11111111'));
  await loadIcons(true);
  version = 'nothing';
  const icon = new ItemIcon();
  icon.show({id: 99999, amount: 1});
  await new Promise(done => setTimeout(done, 20));
  assert.equal(asked, 2);
  assert.equal(icon.element.address, '/api/icons/99999-11111111.png');
});
