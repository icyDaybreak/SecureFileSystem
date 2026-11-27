'use strict';
/*
 * P4-cleanup-C / C-2 browser probe.
 *
 * A real Edge (headless, started by the verifier) is driven through
 * Playwright's CDP connection: connectOverCDP attaches to the running browser,
 * so no browser process is spawned from Node (the DSH sandbox blocks child
 * processes from Node). Every assertion below is read from the live DOM:
 *
 *   * status of GET /files/{aliceId} while logged in as bob is 403;
 *   * document.body.innerText contains the frozen sentence exactly once;
 *   * neither innerText nor the page source contains the JSON `"code"` field,
 *     a storageKey, an object path or the master-key variable name;
 *   * a full-page screenshot and the page source are written next to the JSON.
 *
 * Environment: CDP_URL, LOGIN_URL, TARGET_URL, OUT_DIR, USERNAME, PASSWORD,
 * FROZEN, PW_CORE (absolute path to playwright-core).
 */

const fs = require('fs');
const path = require('path');

const {
    CDP_URL, LOGIN_URL, TARGET_URL, OUT_DIR, USERNAME, PASSWORD, FROZEN, PW_CORE,
} = process.env;

for (const [name, value] of Object.entries({
    CDP_URL, LOGIN_URL, TARGET_URL, OUT_DIR, USERNAME, PASSWORD, FROZEN, PW_CORE,
})) {
    if (!value) {
        console.error(`C2_FAIL missing env ${name}`);
        process.exit(2);
    }
}

const { chromium } = require(PW_CORE);

(async () => {
    const outDir = path.resolve(OUT_DIR);
    fs.mkdirSync(outDir, { recursive: true });

    const result = {
        generatedAt: new Date().toISOString(),
        cdpUrl: CDP_URL,
        loginUrl: LOGIN_URL,
        targetUrl: TARGET_URL,
        username: USERNAME,
        browserVersion: null,
        loginPageTitle: null,
        afterLoginUrl: null,
        status: null,
        finalUrl: null,
        pageTitle: null,
        console: [],
        pageErrors: [],
        checks: {},
    };

    const browser = await chromium.connectOverCDP(CDP_URL);
    result.browserVersion = browser.version();
    const context = await browser.newContext({
        viewport: { width: 1280, height: 800 },
        locale: 'zh-CN',
    });
    const page = await context.newPage();
    page.on('console', (message) => result.console.push(`${message.type()}: ${message.text()}`));
    page.on('pageerror', (error) => result.pageErrors.push(String(error)));

    await page.goto(LOGIN_URL, { waitUntil: 'load' });
    result.loginPageTitle = await page.title();
    await page.fill('#username', USERNAME);
    await page.fill('#password', PASSWORD);
    await Promise.all([
        page.waitForURL('**/files', { timeout: 20000 }),
        page.click('button[type="submit"]'),
    ]);
    result.afterLoginUrl = page.url();

    const response = await page.goto(TARGET_URL, { waitUntil: 'load' });
    result.status = response ? response.status() : null;
    await page.waitForTimeout(500);
    result.finalUrl = page.url();
    result.pageTitle = await page.title();

    const innerText = await page.evaluate(() => document.body.innerText);
    const html = await page.content();
    fs.writeFileSync(path.join(outDir, 'innerText.txt'), innerText, 'utf8');
    fs.writeFileSync(path.join(outDir, 'page.html'), html, 'utf8');
    await page.screenshot({ path: path.join(outDir, 'bob-403.png'), fullPage: true });

    result.innerText = innerText;
    result.innerTextLength = innerText.length;
    const frozenCount = innerText.split(FROZEN).length - 1;
    result.checks.frozenInInnerText = innerText.includes(FROZEN);
    result.checks.frozenCount = frozenCount;

    const forbiddenTokens = ['"code"', 'storageKey', 'storage_key', 'objects/', 'SFS_MASTER_KEY'];
    result.checks.forbidden = {};
    for (const token of forbiddenTokens) {
        result.checks.forbidden[token] = {
            innerText: innerText.includes(token),
            html: html.includes(token),
        };
    }
    result.checks.absolutePath = {
        innerText: /[A-Za-z]:[\\/]/.test(innerText),
        html: /[A-Za-z]:[\\/]/.test(html),
    };

    const forbiddenHit = Object.entries(result.checks.forbidden).some(([, hit]) =>
        hit.innerText || hit.html);
    const pass = result.status === 403
        && result.checks.frozenInInnerText
        && result.checks.frozenCount === 1
        && !forbiddenHit
        && !result.checks.absolutePath.innerText
        && !result.checks.absolutePath.html
        && result.pageErrors.length === 0;
    result.pass = pass;

    fs.writeFileSync(path.join(outDir, 'result.json'), JSON.stringify(result, null, 2), 'utf8');

    await context.close();
    await browser.close().catch(() => {});

    console.log(JSON.stringify({
        pass,
        status: result.status,
        frozenCount,
        forbiddenHit,
        pageErrors: result.pageErrors,
        screenshot: path.join(outDir, 'bob-403.png'),
        outDir,
    }, null, 2));
    process.exit(pass ? 0 : 1);
})().catch((error) => {
    console.error('C2_FAIL', error && error.stack ? error.stack : error);
    process.exit(2);
});
