import { DecimalPipe } from '@angular/common';
import {
  AfterViewInit,
  ChangeDetectionStrategy,
  Component,
  DestroyRef,
  ElementRef,
  effect,
  inject,
  input,
  viewChild,
} from '@angular/core';
import Chart from 'chart.js/auto';
import { BucketMetric } from '../../models/monitoring.model';

const BUCKET_COLORS: Record<string, string> = {
  STANDARD: '#2e7d32',
  SMA_0: '#ef6c00',
  SMA_1: '#f9a825',
  SMA_2: '#d84315',
  NPA: '#b71c1c',
};

@Component({
  selector: 'app-bucket-chart',
  imports: [DecimalPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="bucket-chart-container">
      <div class="canvas-wrap">
        <canvas #chartCanvas aria-label="Accounts per classification bucket"></canvas>
      </div>
      <ul class="bucket-legend">
        @for (bucket of buckets(); track bucket.classification) {
          <li>
            <span class="dot" [style.background]="colorFor(bucket.classification)"></span>
            <strong>{{ bucket.classification }}</strong>: {{ bucket.accountCount }} accounts ({{
              bucket.outstandingAmount | number: '1.2-2'
            }})
          </li>
        }
      </ul>
    </div>
  `,
  styles: `
    .bucket-chart-container {
      display: grid;
      grid-template-columns: minmax(240px, 340px) 1fr;
      gap: 20px;
      align-items: center;
    }
    .canvas-wrap {
      position: relative;
      height: 240px;
    }
    .bucket-legend {
      list-style: none;
      padding: 0;
      margin: 0;
      display: flex;
      flex-direction: column;
      gap: 8px;
    }
    .bucket-legend li {
      display: flex;
      align-items: center;
      gap: 8px;
      font-size: 0.92rem;
    }
    .dot {
      width: 10px;
      height: 10px;
      border-radius: 50%;
      flex-shrink: 0;
    }
    @media (max-width: 720px) {
      .bucket-chart-container {
        grid-template-columns: 1fr;
      }
    }
  `,
})
export class BucketChartComponent implements AfterViewInit {
  private readonly destroyRef = inject(DestroyRef);
  readonly buckets = input.required<BucketMetric[]>();

  private readonly canvasRef = viewChild<ElementRef<HTMLCanvasElement>>('chartCanvas');
  private chart: Chart | null = null;
  private viewReady = false;

  constructor() {
    effect(() => {
      const data = this.buckets();
      if (this.viewReady) {
        this.renderChart(data);
      }
    });

    this.destroyRef.onDestroy(() => {
      this.chart?.destroy();
      this.chart = null;
    });
  }

  ngAfterViewInit(): void {
    this.viewReady = true;
    this.renderChart(this.buckets());
  }

  protected colorFor(classification: string): string {
    return BUCKET_COLORS[classification] ?? '#546e7a';
  }

  private renderChart(data: BucketMetric[]): void {
    const canvas = this.canvasRef()?.nativeElement;
    if (!canvas) {
      return;
    }
    let ctx: CanvasRenderingContext2D | null = null;
    try {
      ctx = canvas.getContext('2d');
    } catch {
      ctx = null;
    }
    if (!ctx) {
      return;
    }

    this.chart?.destroy();
    this.chart = new Chart(ctx, {
      type: 'doughnut',
      data: {
        labels: data.map((item) => item.classification),
        datasets: [
          {
            label: 'Accounts',
            data: data.map((item) => item.accountCount),
            backgroundColor: data.map((item) => this.colorFor(item.classification)),
            borderWidth: 1,
          },
        ],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        plugins: {
          legend: { display: false },
        },
      },
    });
  }
}
