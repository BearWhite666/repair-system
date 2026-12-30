#!/usr/bin/env node
// Compatibility entry point; business lookup has one implementation.
import path from 'node:path';
import {pathToFileURL} from 'node:url';
import {runBusinessCli} from './business-resource-search.mjs';
export {context} from './business-resource-search.mjs';
if(process.argv[1]&&import.meta.url===pathToFileURL(path.resolve(process.argv[1])).href)process.exitCode=runBusinessCli(process.argv.slice(2),{legacy:true});
