import assert from 'node:assert/strict';
import { randomBytes } from 'node:crypto';
import { createRequire } from 'node:module';
import { setTimeout as delay } from 'node:timers/promises';
import { AttoAccount, AttoAmount, AttoMnemonic, toAttoIndex } from '@attocash/commons-core';
import { AttoNodeMockAsyncBuilder } from '@attocash/commons-test';

globalThis.require = createRequire(import.meta.url);

async function readGenesis(baseUrl, key) {
  const url = new URL('/accounts/' + key, baseUrl);
  let lastStatus;
  for (let attempt = 0; attempt < 40; attempt++) {
    const response = await fetch(url, { signal: AbortSignal.timeout(5000) });
    lastStatus = response.status;
    if (lastStatus === 200) return AttoAccount.fromJson(await response.text());
    if (lastStatus !== 404 && lastStatus !== 503) break;
    await delay(500);
  }
  throw new Error('Genesis account lookup returned HTTP ' + lastStatus);
}

async function testLogin(user) {
  const seed = await (await AttoMnemonic.generate()).toSeedAsync();
  const key = await seed.toPrivateKey(toAttoIndex(0));
  const publicKey = String(await key.toPublicKey());
  assert.match(publicKey, /^[0-9a-f]{64}$/i);
  const node = await new AttoNodeMockAsyncBuilder(key)
    .name('atto-node')
    .dbName('ledger_test')
    .dbUser(user)
    .dbPassword(randomBytes(24).toString('hex'))
    .logOutput(false)
    .build();
  try {
    await node.start();
    const account = await readGenesis(node.baseUrl, publicKey);
    assert.equal(String(account.publicKey), publicKey);
    assert.equal(String(account.height), '1');
    assert.equal(String(account.balance), String(AttoAmount.MAX));
    assert.match(String(account.lastTransactionHash), /^[0-9a-f]{64}$/i);
    console.log(user + ': fresh LOCAL node returned the funded genesis account at height 1');
  } finally {
    await node.stop();
  }
}

await testLogin('ledger_app');
await testLogin('root');
