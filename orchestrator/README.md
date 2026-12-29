# PSS1 Dual-AI Orchestrator

This is the first, deliberately safe integration layer for Pixel Starships AI Companion.

## What it does
1. Reads a reviewed task from `orchestrator/tasks/task.json`.
2. Sends it to DeepSeek for an initial review.
3. Sends the task and DeepSeek's output to GPT through the OpenAI API for an independent audit.
4. Sends both reviews to DeepSeek for a disagreement-aware synthesis.
5. Publishes Markdown and JSON reports as a GitHub Actions artifact.

## Required GitHub Actions secrets
- `DEEPSEEK_API_KEY`: create at https://platform.deepseek.com/api_keys
- `OPENAI_API_KEY`: create at https://platform.openai.com/api-keys

The ChatGPT subscription is not an OpenAI API key. API usage is billed separately. The GPT API agent is a model accessed through the OpenAI API; it is not a live session of the ChatGPT Android app.

## Run
Add both secrets in repository Settings -> Secrets and variables -> Actions, then run the **Dual AI Review** workflow manually. Editing the task JSON and pushing it also triggers a run.

## Safety boundary
- No API keys in source code, task files, Android assets, or logs.
- Model output is treated as untrusted text.
- This version does not execute model-generated code, edit application source, create branches, or merge PRs.
- Reports require human review. Automatic code-writing should only be enabled after schema validation, tests, branch isolation, and approval gates exist.
- Keep task inputs free of passwords, personal data, and unrelated secrets.

## Configuration
Defaults: DeepSeek `deepseek-chat` at `https://api.deepseek.com`; GPT `gpt-4.1-mini` at `https://api.openai.com/v1`. Models can be overridden with workflow environment variables.
