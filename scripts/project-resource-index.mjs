import path from 'node:path'
import { indexFile, legacyIndexFile, readIndexSource, resourceHome } from '../.agents/skills/sdlc-workflow/scripts/design-index.mjs'

export const featureIndexPath = resourceHome + '/' + indexFile
export const legacyIndexPath = resourceHome + '/' + legacyIndexFile

/** Share the Skill's index format rules while keeping project-specific CI assertions here. */
export function readProjectIndex(root) {
  const source = readIndexSource(path.join(root, resourceHome))
  if (source.issues.length) throw Error(source.issues.join('; '))
  return source.json
}
