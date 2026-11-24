/**
 * HTTP layer: controllers, the /health probe, and error translation.
 *
 * <p>Dependency direction: web -&gt; service -&gt; mapper. A controller must never
 * call a mapper directly, and response bodies follow 10-spec §3.2 exactly
 * ({@code code} + {@code message}, nothing else).</p>
 */
package com.sfs.web;
