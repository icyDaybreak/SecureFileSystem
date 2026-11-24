/**
 * HTTP entry points: controllers, the /health probe, and error translation.
 *
 * <p>Dependency direction: controller -&gt; service -&gt; mapper. A controller must
 * never call a mapper directly; request/response bodies live in {@code dto} and
 * follow 10-spec §3.2 exactly ({@code code} + {@code message}, nothing else).</p>
 */
package com.sfs.controller;
