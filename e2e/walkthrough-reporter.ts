import * as fs from 'fs';
import * as path from 'path';
import { execSync } from 'child_process';
import type { FullConfig, FullResult, Reporter, Suite, TestCase } from '@playwright/test/reporter';

function getCommitHash(): string {
  if (process.env.GITHUB_SHA) return process.env.GITHUB_SHA.slice(0, 8);
  try {
    return execSync('git rev-parse --short HEAD', { encoding: 'utf-8' }).trim();
  } catch {
    return 'local';
  }
}

function statusIcon(status: string): string {
  switch (status) {
    case 'passed':
    case 'expected':
      return '✅';
    case 'failed':
    case 'unexpected':
    case 'timedOut':
      return '❌';
    case 'skipped':
      return '⏭️';
    case 'flaky':
      return '⚠️';
    case 'interrupted':
      return '🛑';
    default:
      return '❓';
  }
}

class WalkthroughReporter implements Reporter {
  private tests: { name: string; suite: string; status: string }[] = [];

  onTestEnd(test: TestCase) {
    const suiteTitles: string[] = [];
    let parent = test.parent;
    while (parent) {
      if (parent.title) suiteTitles.unshift(parent.title);
      parent = parent.parent;
    }

    this.tests.push({
      name: test.title,
      suite: suiteTitles.join(' > '),
      status: test.outcome(),
    });
  }

  async onEnd(result: FullResult) {
    const artifactsDir = path.resolve(__dirname, '../artifacts/e2e/latest');
    fs.mkdirSync(artifactsDir, { recursive: true });

    const timestamp = new Date().toISOString();
    const commit = getCommitHash();
    const env = process.env.E2E_BASE_URL ?? 'http://localhost:3000';

    const passed = this.tests.filter((t) => t.status === 'expected').length;
    const failed = this.tests.filter((t) => t.status === 'unexpected' || t.status === 'timedOut').length;
    const skipped = this.tests.filter((t) => t.status === 'skipped').length;
    const flaky = this.tests.filter((t) => t.status === 'flaky').length;
    const total = this.tests.length;

    let md = `# Walkthrough E2E — VINDA\n\n`;
    md += `**Fecha:** ${timestamp}\n`;
    md += `**Commit:** ${commit}\n`;
    md += `**Entorno:** ${env}\n`;
    md += `**Duración:** ${(result.duration / 1000).toFixed(1)}s\n`;
    md += `**Estado general:** ${result.status}\n\n`;

    md += `## Resumen\n\n`;
    md += `| Estado | Cantidad |\n`;
    md += `|--------|----------|\n`;
    md += `| Passed | ${passed} |\n`;
    md += `| Failed | ${failed} |\n`;
    md += `| Skipped | ${skipped} |\n`;
    if (flaky > 0) md += `| Flaky | ${flaky} |\n`;
    md += `| **Total** | **${total}** |\n\n`;

    if (this.tests.length > 0) {
      md += `## Tests ejecutados\n\n`;
      md += `| # | Nombre | Suite | Estado |\n`;
      md += `|---|--------|-------|--------|\n`;
      this.tests.forEach((t, i) => {
        md += `| ${i + 1} | ${t.name} | ${t.suite} | ${statusIcon(t.status)} |\n`;
      });
      md += '\n';
    }

    md += `## Artifacts generados\n\n`;
    md += `- HTML Report: \`artifacts/e2e/latest/playwright-report/index.html\`\n`;
    md += `- JSON Results: \`artifacts/e2e/latest/results.json\`\n`;
    md += `- Traces/videos: \`artifacts/e2e/latest/test-results/\` (solo en caso de fallos)\n`;

    const walkthroughPath = path.join(artifactsDir, 'walkthrough.md');
    fs.writeFileSync(walkthroughPath, md, 'utf-8');
  }
}

export default WalkthroughReporter;
