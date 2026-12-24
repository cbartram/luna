import assert from 'node:assert/strict';
import {test} from 'node:test';
import {beyond} from '../../main/resources/dashboard/book.js';
import {gapBetween, offersAt, ranked, stepToAsk, usedOnExchange} from '../../main/resources/dashboard/market.js';

const nothing = {tradeable: true, buyOffers: 0, sellOffers: 0, trades: 0};

test('an item is used on the exchange with an offer or a trade, and never one that cannot be there', () => {
  assert.equal(usedOnExchange(nothing), false);
  assert.equal(usedOnExchange({...nothing, sellOffers: 1}), true);
  assert.equal(usedOnExchange({...nothing, lastTrade: 5}), true);
  assert.equal(usedOnExchange({...nothing, tradeable: false, trades: 3}), false);
});

test('the gap is from the best buy to the best sell, and needs both', () => {
  assert.deepEqual(gapBetween({bestBuy: 200, bestSell: 210}), {coins: 10, percent: 5});
  assert.deepEqual(gapBetween({bestBuy: 200, bestSell: 190}), {coins: -10, percent: -5});
  assert.equal(gapBetween({bestBuy: 200}), undefined);
});

test('a step of the order book lists the offers of its side at its price', () => {
  const offers = [{type: 'BUY', price: 5}, {type: 'BUY', price: 4}, {type: 'SELL', price: 5}];
  assert.deepEqual(offersAt(offers, {type: 'BUY', price: 5}), [offers[0]]);
  assert.equal(offersAt(offers, undefined), offers);
});

test('what is at prices that are not listed is told apart from the listed ones', () => {
  assert.equal(beyond([{quantity: 3}, {quantity: 4}], 10), 3);
  assert.equal(beyond([], 0), 0);
});

test('a step is asked for only when the answer does not list all of its offers', () => {
  const offers = [{type: 'BUY', price: 5}];
  const market = {offers, buyLevels: [{price: 5, offers: 1}, {price: 4, offers: 2}], sellLevels: []};
  assert.equal(stepToAsk(market, undefined), undefined);
  assert.equal(stepToAsk(market, {type: 'BUY', price: 5}), undefined);
  assert.deepEqual(stepToAsk(market, {type: 'BUY', price: 4}), {type: 'BUY', price: 4});
  // A price that is gone from a short book has no offers, and one beyond a full list may have some.
  assert.equal(stepToAsk(market, {type: 'SELL', price: 9}), undefined);
  const deep = {...market, sellLevels: Array.from({length: 200}, (_, price) => ({price, offers: 1}))};
  assert.deepEqual(stepToAsk(deep, {type: 'SELL', price: 999}), {type: 'SELL', price: 999});
});

test('the best offers of both sides have the first ranks', () => {
  const offers = [{type: 'BUY', price: 5}, {type: 'BUY', price: 4}, {type: 'SELL', price: 6}];
  assert.deepEqual(ranked(offers).map(({rank}) => rank), [0, 1, 0]);
});
