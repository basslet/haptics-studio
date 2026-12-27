/**
 * What Check for Updates relies on, asked of GitHub and of Electron's net.fetch. Opens no window:
 *   npx electron scripts/probe_releases.js
 */
const http = require('http');
const https = require('https');
const semver = require('semver');
const {app, net} = require('electron');

const API = 'https://api.github.com/repos';
const PAGE = 'https://github.com/basslet/haptics-studio/releases/tag/';
const headers = {'User-Agent': 'haptics-studio'};
let failed = 0;

function check(name, ok, seen) {
  if (!ok) failed += 1;
  console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}: ${JSON.stringify(seen)}`);
}

const outcome = promise =>
  promise.then(
    r => r.status,
    e => `${e.name}: ${e.message}`,
  );

async function github() {
  const get = path =>
    net.fetch(`${API}/${path}`, {headers, credentials: 'omit'});
  const response = await get('basslet/haptics-studio/releases?per_page=100');
  const releases = await response.json();
  console.log(
    'OBSERVED limit per hour:',
    response.headers.get('x-ratelimit-limit'),
  );
  console.log(
    'OBSERVED',
    releases.map(r => [r.tag_name, r.prerelease, r.html_url]),
  );
  check(
    'the list needs no login',
    response.status === 200 && releases.length > 0,
    releases.length,
  );
  check(
    'every tag is a version',
    releases.every(r => semver.valid(r.tag_name)),
    releases.map(r => r.tag_name),
  );
  check(
    'prerelease agrees with the version',
    releases.every(
      r => r.prerelease === (semver.prerelease(r.tag_name) !== null),
    ),
    releases.map(r => r.prerelease),
  );
  check(
    'html_url is the page of the tag',
    releases.every(r => r.html_url === PAGE + r.tag_name),
    releases[0].html_url,
  );
  const page = await net.fetch(releases[0].html_url, {credentials: 'omit'});
  check('the page opens without a login', page.status === 200, page.status);
  const missing = await net.fetch(`${PAGE}v0.0.0-none`, {
    credentials: 'omit',
  });
  check(
    'control: the page of an unknown tag does not',
    missing.status === 404,
    missing.status,
  );
  const unknown = await get('basslet/haptics-studio-none/releases');
  check(
    'control: a refusal resolves with ok false',
    !unknown.ok,
    unknown.status,
  );
  const latest = await get('basslet/haptics-studio/releases/latest');
  const leftOut =
    latest.status === 404 || (await latest.json()).prerelease === false;
  check('"latest release" leaves pre-releases out', leftOut, latest.status);
  const nameless = await new Promise((done, reject) =>
    https
      .get(`${API}/basslet/haptics-studio/releases`, r => {
        r.resume();
        done(r.statusCode);
      })
      .on('error', reject),
  );
  check(
    'a request without a User-Agent is refused',
    nameless === 403,
    nameless,
  );
  const many = await (
    await get('electron/electron/releases?per_page=100')
  ).json();
  const versions = many.map(r => r.tag_name);
  check('per_page=100 gives 100', many.length === 100, many.length);
  check(
    'the list is not in order of version',
    versions.join() !== semver.rsort([...versions]).join(),
    versions.slice(0, 4),
  );
}

async function electronFetch() {
  let seen;
  let asked = 0;
  const server = http.createServer((request, response) => {
    seen = request.headers;
    if (request.url === '/kept') {
      asked += 1;
      response
        .writeHead(200, {'Cache-Control': 'public, max-age=60'})
        .end('[]');
      return;
    }
    if (request.url === '/slow-body')
      response.writeHead(200, {'Content-Type': 'application/json'}).write('[');
    else if (request.url !== '/silent') response.writeHead(403).end('{}');
  });
  await new Promise(done => server.listen(0, '127.0.0.1', done));
  const local = `http://127.0.0.1:${server.address().port}`;
  const refused = await net.fetch(local, {headers, credentials: 'omit'});
  check('403 resolves with ok false', !refused.ok, refused.status);
  check(
    'only the given User-Agent is sent',
    seen['user-agent'] === 'haptics-studio',
    seen,
  );
  await net.fetch(local);
  console.log('OBSERVED default User-Agent:', seen['user-agent']);
  const kept = `${local}/kept`;
  const count = async cache => {
    const before = asked;
    for (let i = 0; i < 2; i++) await (await net.fetch(kept, {cache})).text();
    return asked - before;
  };
  const defaults = await count('default');
  check(
    'control: an answer that may be kept is asked for once',
    defaults === 1,
    defaults,
  );
  const noStore = await count('no-store');
  check("cache 'no-store' asks every time", noStore === 2, noStore);
  const silent = await outcome(
    net.fetch(`${local}/silent`, {signal: AbortSignal.timeout(500)}),
  );
  check('no answer: the timeout rejects', /Timeout/.test(silent), silent);
  const slow = await net.fetch(`${local}/slow-body`, {
    signal: AbortSignal.timeout(500),
  });
  const body = await Promise.race([
    outcome(slow.json()),
    new Promise(done => setTimeout(done, 3000, 'still waiting')),
  ]);
  check(
    'an answer that never ends: the timeout rejects',
    /abort/i.test(body),
    body,
  );
  server.closeAllConnections();
  server.close();
  const offline = await outcome(net.fetch(local, {headers}));
  check('no connection: rejects', /ERR_/.test(offline), offline);
}

setTimeout(() => {
  console.error('FAIL no end after a minute');
  app.exit(1);
}, 60000);

app
  .whenReady()
  .then(electronFetch)
  .then(github)
  .catch(error => {
    failed += 1;
    console.error(error);
  })
  .finally(() => app.exit(failed ? 1 : 0));
