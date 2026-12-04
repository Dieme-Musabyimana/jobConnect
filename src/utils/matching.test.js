import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { analyzeSkillsGap, calculateMatch } from './matching.js';

const cases = JSON.parse(readFileSync(new URL('../test/resources/matching-cases.json', import.meta.url), 'utf8'));

for (const testCase of cases) {
  test(testCase.name, () => {
    assert.equal(calculateMatch(testCase.user, testCase.job).score, testCase.expectedScore);
  });
}

test('skills gap reports exact missing skills', () => {
  const gap = analyzeSkillsGap(
    { skills: ['JavaScript', 'Git'] },
    { requiredSkills: ['JavaScript', 'React', 'Git', 'REST APIs'] }
  );
  assert.deepEqual(gap.matchedSkills, ['JavaScript', 'Git']);
  assert.deepEqual(gap.missingSkills, ['React', 'REST APIs']);
});
