export interface ModelPersonality {
  label: string;
  accent: string;
  glow: string;
}

const PERSONALITIES: Array<{ match: RegExp; personality: ModelPersonality }> = [
  {
    match: /code|coder|codestral|starcoder|deepseek-coder/i,
    personality: { label: 'Code focused', accent: '#72c7d7', glow: 'rgba(114, 199, 215, 0.18)' },
  },
  {
    match: /creative|wizard|mythomax|story|roleplay/i,
    personality: { label: 'Creative', accent: '#c4a0ed', glow: 'rgba(196, 160, 237, 0.18)' },
  },
  {
    match: /reason|think|deepseek-r1|qwq|r1-/i,
    personality: { label: 'Reasoning', accent: '#8faeff', glow: 'rgba(143, 174, 255, 0.18)' },
  },
  {
    match: /vision|llava|qwen.*vl|pixtral|multimodal/i,
    personality: { label: 'Multimodal', accent: '#8ed0ad', glow: 'rgba(142, 208, 173, 0.18)' },
  },
];

const DEFAULT_PERSONALITY: ModelPersonality = {
  label: 'General',
  accent: '#c9ced4',
  glow: 'rgba(201, 206, 212, 0.15)',
};

/** A lightweight visual cue based on model catalog metadata, not a claim about its behavior. */
export function modelPersonality(modelId: string): ModelPersonality {
  return PERSONALITIES.find(({ match }) => match.test(modelId))?.personality ?? DEFAULT_PERSONALITY;
}
