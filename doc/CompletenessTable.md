# Rembulan completeness table

### Missing language/runtime features

 * garbage collection, `__gc` metamethod
 * binary chunks (`load`, `loadfile`, `dofile`, `string.dump`)
 * strings:
    - string library locale support
 * tables:
    - weak tables
    - efficient array tables 

### Standard library

Statuses:

 * ![complete](img/complete.png) -- full compatibility: if it doesn't work, it's a bug
 * ![partial](img/partial.png) -- partial compatibility, caveats apply
 * ![stub](img/stub.png) -- a stub; does not cause an error in most cases, but has no effect
 * ![not implemented](img/not-implemented.png) -- not implemented; an error-throwing stub is present
 * ![missing](img/missing.png) -- not implemented; no stub present (will evaluate to `nil`)

| Entry | Status | Notes |
| --- | :---: | --- |
| [`assert`](http://www.lua.org/manual/5.3/manual.html#pdf-assert) | ![complete](img/complete.png) | |
| [`collectgarbage`](http://www.lua.org/manual/5.3/manual.html#pdf-collectgarbage) | ![not implemented](img/not-implemented.png) | raises an error: the JVM manages the memory |
| [`dofile`](http://www.lua.org/manual/5.3/manual.html#pdf-dofile) | ![partial](img/partial.png) | binary chunks not supported, stdin mode not supported |
| [`error`](http://www.lua.org/manual/5.3/manual.html#pdf-error) | ![complete](img/complete.png) | |
| [`_G`](http://www.lua.org/manual/5.3/manual.html#pdf-_G) | ![complete](img/complete.png) | |
| [`getmetatable`](http://www.lua.org/manual/5.3/manual.html#pdf-getmetatable) | ![complete](img/complete.png) | |
| [`ipairs`](http://www.lua.org/manual/5.3/manual.html#pdf-ipairs) | ![complete](img/complete.png) | the `__ipairs` metamethod (deprecated) only with the compatibility with Lua 5.2, see below |
| [`load`](http://www.lua.org/manual/5.3/manual.html#pdf-load) | ![partial](img/partial.png) | binary chunks not supported |
| [`loadfile`](http://www.lua.org/manual/5.3/manual.html#pdf-loadfile) | ![partial](img/partial.png) | binary chunks not supported, stdin mode not supported |
| [`next`](http://www.lua.org/manual/5.3/manual.html#pdf-next) | ![complete](img/complete.png)| |
| [`pairs`](http://www.lua.org/manual/5.3/manual.html#pdf-pairs) | ![complete](img/complete.png) | |
| [`pcall`](http://www.lua.org/manual/5.3/manual.html#pdf-pcall) | ![complete](img/complete.png)| |
| [`print`](http://www.lua.org/manual/5.3/manual.html#pdf-print) | ![complete](img/complete.png) | |
| [`rawequal`](http://www.lua.org/manual/5.3/manual.html#pdf-rawequal) | ![complete](img/complete.png) | |
| [`rawget`](http://www.lua.org/manual/5.3/manual.html#pdf-rawget) | ![complete](img/complete.png) | |
| [`rawlen`](http://www.lua.org/manual/5.3/manual.html#pdf-rawlen) | ![complete](img/complete.png) | |
| [`rawset`](http://www.lua.org/manual/5.3/manual.html#pdf-rawset) | ![complete](img/complete.png) | |
| [`select`](http://www.lua.org/manual/5.3/manual.html#pdf-select) | ![complete](img/complete.png) | |
| [`setmetatable`](http://www.lua.org/manual/5.3/manual.html#pdf-setmetatable) | ![partial](img/partial.png) | no support for weak tables |
| [`tonumber`](http://www.lua.org/manual/5.3/manual.html#pdf-tonumber) | ![complete](img/complete.png) | |
| [`tostring`](http://www.lua.org/manual/5.3/manual.html#pdf-tostring) | ![complete](img/complete.png) | |
| [`type`](http://www.lua.org/manual/5.3/manual.html#pdf-type) | ![complete](img/complete.png) | |
| [`_VERSION`](http://www.lua.org/manual/5.3/manual.html#pdf-_VERSION) | ![complete](img/complete.png) | |
| [`xpcall`](http://www.lua.org/manual/5.3/manual.html#pdf-xpcall) | ![complete](img/complete.png) | |
| [`coroutine.create`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.create) | ![complete](img/complete.png) | |
| [`coroutine.isyieldable`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.isyieldable) | ![complete](img/complete.png) | |
| [`coroutine.resume`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.resume) | ![complete](img/complete.png) | |
| [`coroutine.running`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.running) | ![complete](img/complete.png) | |
| [`coroutine.status`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.status) | ![complete](img/complete.png) | |
| [`coroutine.wrap`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.wrap) | ![complete](img/complete.png) | |
| [`coroutine.yield`](http://www.lua.org/manual/5.3/manual.html#pdf-coroutine.yield) | ![complete](img/complete.png) | |
| [`require`](http://www.lua.org/manual/5.3/manual.html#pdf-require) | ![complete](img/complete.png) | |
| [`package.config`](http://www.lua.org/manual/5.3/manual.html#pdf-package.config) | ![complete](img/complete.png) | |
| [`package.cpath`](http://www.lua.org/manual/5.3/manual.html#pdf-package.cpath) | ![stub](img/stub.png) | empty: C libraries are not supported |
| [`package.loaded`](http://www.lua.org/manual/5.3/manual.html#pdf-package.loaded) | ![complete](img/complete.png) | |
| [`package.loadlib`](http://www.lua.org/manual/5.3/manual.html#pdf-package.loadlib) | ![not implemented](img/not-implemented.png) | incompatible with Rembulan |
| [`package.path`](http://www.lua.org/manual/5.3/manual.html#pdf-package.path) | ![partial](img/partial.png) | default path assumes a Unix-like environment |
| [`package.preload`](http://www.lua.org/manual/5.3/manual.html#pdf-package.preload) | ![complete](img/complete.png) | |
| [`package.searchers`](http://www.lua.org/manual/5.3/manual.html#pdf-package.searchers) | ![partial](img/partial.png) | no searchers for C libraries; a searcher for Java libraries (`LoaderProvider`) instead |
| [`package.searchpath`](http://www.lua.org/manual/5.3/manual.html#pdf-package.searchpath) | ![complete](img/complete.png) | |
| [`string.byte`](http://www.lua.org/manual/5.3/manual.html#pdf-string.byte) | ![complete](img/complete.png) | |
| [`string.char`](http://www.lua.org/manual/5.3/manual.html#pdf-string.char) | ![complete](img/complete.png) | |
| [`string.dump`](http://www.lua.org/manual/5.3/manual.html#pdf-string.dump) | ![not implemented](img/not-implemented.png) | raises an error for every function: functions are compiled to JVM bytecode |
| [`string.find`](http://www.lua.org/manual/5.3/manual.html#pdf-string.find) | ![complete](img/complete.png) | |
| [`string.format`](http://www.lua.org/manual/5.3/manual.html#pdf-string.format) | ![complete](img/complete.png) | |
| [`string.gmatch`](http://www.lua.org/manual/5.3/manual.html#pdf-string.gmatch) | ![complete](img/complete.png) | |
| [`string.gsub`](http://www.lua.org/manual/5.3/manual.html#pdf-string.gsub) | ![complete](img/complete.png) | |
| [`string.len`](http://www.lua.org/manual/5.3/manual.html#pdf-string.len) | ![complete](img/complete.png) | |
| [`string.lower`](http://www.lua.org/manual/5.3/manual.html#pdf-string.lower) | ![complete](img/complete.png) | |
| [`string.match`](http://www.lua.org/manual/5.3/manual.html#pdf-string.match) | ![complete](img/complete.png) | |
| [`string.pack`](http://www.lua.org/manual/5.3/manual.html#pdf-string.pack) | ![complete](img/complete.png) | |
| [`string.packsize`](http://www.lua.org/manual/5.3/manual.html#pdf-string.packsize) | ![complete](img/complete.png) | |
| [`string.rep`](http://www.lua.org/manual/5.3/manual.html#pdf-string.rep) | ![complete](img/complete.png) | |
| [`string.reverse`](http://www.lua.org/manual/5.3/manual.html#pdf-string.reverse) | ![complete](img/complete.png) | |
| [`string.sub`](http://www.lua.org/manual/5.3/manual.html#pdf-string.sub) | ![complete](img/complete.png) | |
| [`string.unpack`](http://www.lua.org/manual/5.3/manual.html#pdf-string.unpack) | ![complete](img/complete.png) | |
| [`string.upper`](http://www.lua.org/manual/5.3/manual.html#pdf-string.upper) | ![complete](img/complete.png) | |
| [`utf8.char`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.char) | ![complete](img/complete.png) | |
| [`utf8.charpattern`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.charpattern) | ![complete](img/complete.png) | |
| [`utf8.codes`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.codes) | ![complete](img/complete.png) | |
| [`utf8.codepoint`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.codepoint) | ![complete](img/complete.png) | |
| [`utf8.len`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.len) | ![complete](img/complete.png) | |
| [`utf8.offset`](http://www.lua.org/manual/5.3/manual.html#pdf-utf8.offset) | ![complete](img/complete.png) | |
| [`table.concat`](http://www.lua.org/manual/5.3/manual.html#pdf-table.concat) | ![complete](img/complete.png) | |
| [`table.insert`](http://www.lua.org/manual/5.3/manual.html#pdf-table.insert) | ![complete](img/complete.png) | |
| [`table.move`](http://www.lua.org/manual/5.3/manual.html#pdf-table.move) | ![complete](img/complete.png) | |
| [`table.pack`](http://www.lua.org/manual/5.3/manual.html#pdf-table.pack) | ![complete](img/complete.png) | |
| [`table.remove`](http://www.lua.org/manual/5.3/manual.html#pdf-table.remove) | ![complete](img/complete.png) | |
| [`table.sort`](http://www.lua.org/manual/5.3/manual.html#pdf-table.sort) | ![complete](img/complete.png) | |
| [`table.unpack`](http://www.lua.org/manual/5.3/manual.html#pdf-table.unpack) | ![complete](img/complete.png) | |
| [`math.abs`](http://www.lua.org/manual/5.3/manual.html#pdf-math.abs) | ![complete](img/complete.png) | |
| [`math.acos`](http://www.lua.org/manual/5.3/manual.html#pdf-math.acos) | ![complete](img/complete.png) | |
| [`math.asin`](http://www.lua.org/manual/5.3/manual.html#pdf-math.asin) | ![complete](img/complete.png) | |
| [`math.atan`](http://www.lua.org/manual/5.3/manual.html#pdf-math.atan) | ![complete](img/complete.png) | |
| [`math.ceil`](http://www.lua.org/manual/5.3/manual.html#pdf-math.ceil) | ![complete](img/complete.png) | |
| [`math.cos`](http://www.lua.org/manual/5.3/manual.html#pdf-math.cos) | ![complete](img/complete.png) | |
| [`math.deg`](http://www.lua.org/manual/5.3/manual.html#pdf-math.deg) | ![complete](img/complete.png) | |
| [`math.exp`](http://www.lua.org/manual/5.3/manual.html#pdf-math.exp) | ![complete](img/complete.png) | |
| [`math.floor`](http://www.lua.org/manual/5.3/manual.html#pdf-math.floor) | ![complete](img/complete.png) | |
| [`math.fmod`](http://www.lua.org/manual/5.3/manual.html#pdf-math.fmod) | ![complete](img/complete.png) | |
| [`math.huge`](http://www.lua.org/manual/5.3/manual.html#pdf-math.huge) | ![complete](img/complete.png) | |
| [`math.log`](http://www.lua.org/manual/5.3/manual.html#pdf-math.log) | ![complete](img/complete.png) | |
| [`math.max`](http://www.lua.org/manual/5.3/manual.html#pdf-math.max) | ![complete](img/complete.png) | |
| [`math.maxinteger`](http://www.lua.org/manual/5.3/manual.html#pdf-math.maxinteger) | ![complete](img/complete.png) | |
| [`math.min`](http://www.lua.org/manual/5.3/manual.html#pdf-math.min) | ![complete](img/complete.png) | |
| [`math.mininteger`](http://www.lua.org/manual/5.3/manual.html#pdf-math.mininteger) | ![complete](img/complete.png) | |
| [`math.modf`](http://www.lua.org/manual/5.3/manual.html#pdf-math.modf) | ![complete](img/complete.png) | |
| [`math.pi`](http://www.lua.org/manual/5.3/manual.html#pdf-math.pi) | ![complete](img/complete.png) | |
| [`math.rad`](http://www.lua.org/manual/5.3/manual.html#pdf-math.rad) | ![complete](img/complete.png) | |
| [`math.random`](http://www.lua.org/manual/5.3/manual.html#pdf-math.random) | ![complete](img/complete.png) | |
| [`math.randomseed`](http://www.lua.org/manual/5.3/manual.html#pdf-math.randomseed) | ![complete](img/complete.png) | |
| [`math.sin`](http://www.lua.org/manual/5.3/manual.html#pdf-math.sin) | ![complete](img/complete.png) | |
| [`math.sqrt`](http://www.lua.org/manual/5.3/manual.html#pdf-math.sqrt) | ![complete](img/complete.png) | |
| [`math.tan`](http://www.lua.org/manual/5.3/manual.html#pdf-math.tan) | ![complete](img/complete.png) | |
| [`math.tointeger`](http://www.lua.org/manual/5.3/manual.html#pdf-math.tointeger) | ![complete](img/complete.png) | |
| [`math.type`](http://www.lua.org/manual/5.3/manual.html#pdf-math.type) | ![complete](img/complete.png) | |
| [`math.ult`](http://www.lua.org/manual/5.3/manual.html#pdf-math.ult) | ![complete](img/complete.png) | |
| [`io.close`](http://www.lua.org/manual/5.3/manual.html#pdf-io.close) | ![complete](img/complete.png) | |
| [`io.flush`](http://www.lua.org/manual/5.3/manual.html#pdf-io.flush) | ![complete](img/complete.png) | |
| [`io.input`](http://www.lua.org/manual/5.3/manual.html#pdf-io.input) | ![complete](img/complete.png) | |
| [`io.lines`](http://www.lua.org/manual/5.3/manual.html#pdf-io.lines) | ![complete](img/complete.png) | |
| [`io.open`](http://www.lua.org/manual/5.3/manual.html#pdf-io.open) | ![complete](img/complete.png) | files of the runtime environment's file system |
| [`io.output`](http://www.lua.org/manual/5.3/manual.html#pdf-io.output) | ![complete](img/complete.png) | |
| [`io.popen`](http://www.lua.org/manual/5.3/manual.html#pdf-io.popen) | ![complete](img/complete.png) | depends on the runtime environment |
| [`io.read`](http://www.lua.org/manual/5.3/manual.html#pdf-io.read) | ![complete](img/complete.png) | |
| [`io.stdin`](http://www.lua.org/manual/5.3/manual.html#pdf-io.stdin) | ![complete](img/complete.png) | |
| [`io.stderr`](http://www.lua.org/manual/5.3/manual.html#pdf-io.stderr) | ![complete](img/complete.png) | |
| [`io.stdout`](http://www.lua.org/manual/5.3/manual.html#pdf-io.stdout) | ![complete](img/complete.png) | |
| [`io.tmpfile`](http://www.lua.org/manual/5.3/manual.html#pdf-io.tmpfile) | ![complete](img/complete.png) | depends on the runtime environment |
| [`io.type`](http://www.lua.org/manual/5.3/manual.html#pdf-io.type) | ![complete](img/complete.png) | |
| [`io.write`](http://www.lua.org/manual/5.3/manual.html#pdf-io.write) | ![complete](img/complete.png) | |
| [`file:close`](http://www.lua.org/manual/5.3/manual.html#pdf-file:close) | ![complete](img/complete.png) | |
| [`file:flush`](http://www.lua.org/manual/5.3/manual.html#pdf-file:flush) | ![complete](img/complete.png) | |
| [`file:lines`](http://www.lua.org/manual/5.3/manual.html#pdf-file:lines) | ![complete](img/complete.png) | |
| [`file:read`](http://www.lua.org/manual/5.3/manual.html#pdf-file:read) | ![complete](img/complete.png) | |
| [`file:seek`](http://www.lua.org/manual/5.3/manual.html#pdf-file:seek) | ![complete](img/complete.png) | |
| [`file:setvbuf`](http://www.lua.org/manual/5.3/manual.html#pdf-file:setvbuf) | ![partial](img/partial.png) | files opened with `io.open` write out at once in every mode |
| [`file:write`](http://www.lua.org/manual/5.3/manual.html#pdf-file:write) | ![complete](img/complete.png) | |
| [`os.clock`](http://www.lua.org/manual/5.3/manual.html#pdf-os.clock) | ![partial](img/partial.png) | meaning depends on the runtime environment (the system one: CPU time of the current thread) |
| [`os.date`](http://www.lua.org/manual/5.3/manual.html#pdf-os.date) | ![complete](img/complete.png) | |
| [`os.difftime`](http://www.lua.org/manual/5.3/manual.html#pdf-os.difftime) | ![complete](img/complete.png) | |
| [`os.execute`](http://www.lua.org/manual/5.3/manual.html#pdf-os.execute) | ![complete](img/complete.png) | depends on the runtime environment |
| [`os.exit`](http://www.lua.org/manual/5.3/manual.html#pdf-os.exit) | ![complete](img/complete.png) | depends on the runtime environment |
| [`os.getenv`](http://www.lua.org/manual/5.3/manual.html#pdf-os.getenv) | ![complete](img/complete.png) | |
| [`os.remove`](http://www.lua.org/manual/5.3/manual.html#pdf-os.remove) | ![complete](img/complete.png) | |
| [`os.rename`](http://www.lua.org/manual/5.3/manual.html#pdf-os.rename) | ![complete](img/complete.png) | |
| [`os.setlocale`](http://www.lua.org/manual/5.3/manual.html#pdf-os.setlocale) | ![partial](img/partial.png) | only the C locale |
| [`os.time`](http://www.lua.org/manual/5.3/manual.html#pdf-os.time) | ![complete](img/complete.png) | |
| [`os.tmpname`](http://www.lua.org/manual/5.3/manual.html#pdf-os.tmpname) | ![complete](img/complete.png) | depends on the runtime environment |
| [`debug.debug`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.debug) | ![not implemented](img/not-implemented.png) | unlikely to be implemented |
| [`debug.gethook`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.gethook) | ![not implemented](img/not-implemented.png) | instruction hooks incompatible |
| [`debug.getinfo`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getinfo) | ![partial](img/partial.png) | no function names (`n`), valid lines (`L`) or tail calls (`t`) |
| [`debug.getlocal`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getlocal) | ![not implemented](img/not-implemented.png) | incompatible |
| [`debug.getmetatable`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getmetatable) | ![complete](img/complete.png) | |
| [`debug.getregistry`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getregistry) | ![not implemented](img/not-implemented.png) | |
| [`debug.getupvalue`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getupvalue) | ![complete](img/complete.png) | |
| [`debug.getuservalue`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.getuservalue) | ![complete](img/complete.png) | |
| [`debug.sethook`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.sethook) | ![not implemented](img/not-implemented.png) | instruction hooks incompatible |
| [`debug.setlocal`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.setlocal) | ![not implemented](img/not-implemented.png) | incompatible |
| [`debug.setmetatable`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.setmetatable) | ![complete](img/complete.png) | |
| [`debug.setupvalue`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.setupvalue) | ![complete](img/complete.png) | |
| [`debug.setuservalue`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.setuservalue) | ![complete](img/complete.png) | |
| [`debug.traceback`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.traceback) | ![partial](img/partial.png) | functions are named by their module or where they are defined, not by the calls |
| [`debug.upvalueid`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.upvalueid) | ![complete](img/complete.png) | |
| [`debug.upvaluejoin`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.upvaluejoin) | ![complete](img/complete.png) | |
| [`debug.upvaluejoin`](http://www.lua.org/manual/5.3/manual.html#pdf-debug.upvaluejoin) | ![complete](img/complete.png) | |

### Compatibility with Lua 5.2

What PUC-Lua 5.3 keeps for compatibility with Lua 5.2 when it is built with `LUA_COMPAT_5_2`
(deprecated, see §8 of the Lua 5.3 manual) is not installed by default. With
`StandardLibrary.withCompat52(true)` (or `Compat52Lib.installInto`), there are:

 * the functions `math.atan2` (the same function as `math.atan`), `math.cosh`, `math.sinh`,
   `math.tanh`, `math.pow`, `math.frexp`, `math.ldexp` and `math.log10`;
 * the library `bit32`;
 * the `__ipairs` metamethod: `ipairs(t)` calls it with `t` and returns its first three results.

The standalone REPL (`rembulan-standalone`) installs it, as PUC-Lua's `lua` command does.
