/**
 * Business services and the single place where authorization is decided
 * (10-spec I-2). Transaction boundaries live here.
 *
 * <p>May depend on mapper, entity, crypto, storage and audit; must not depend
 * on web/servlet types. Implemented from P4-① onward.</p>
 */
package com.sfs.service;
