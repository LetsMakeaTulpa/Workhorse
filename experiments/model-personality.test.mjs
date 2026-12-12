import { asUrl, bundle, tmpPath } from './lib/build.mjs';

const modulePath = tmpPath('model-personality.mjs');
bundle('src/lib/modelPersonality.ts', modulePath);
const { modelPersonality } = await import(`${asUrl(modulePath)}?t=${Date.now()}`);

const cases = [
  ['org/DeepSeek-Coder-V2', 'Code focused'],
  ['WizardLM-2', 'Creative'],
  ['deepseek-r1-distill', 'Reasoning'],
  ['Qwen2.5-VL', 'Multimodal'],
  ['unspecified-model', 'General'],
];

for (const [model, expected] of cases) {
  const personality = modelPersonality(model);
  const ok = personality.label === expected && /^#[\da-f]{6}$/i.test(personality.accent);
  console.log(`${ok ? 'PASS' : 'FAIL'}  ${model} maps to ${expected} with a valid theme accent`);
  if (!ok) process.exitCode = 1;
}
