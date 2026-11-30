import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { LoadingService } from './core/services/loading.service';

describe('App', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([])],
    }).compileComponents();
  });

  it('should create the app', () => {
    const fixture = TestBed.createComponent(App);
    const app = fixture.componentInstance;
    expect(app).toBeTruthy();
  });

  it('should render router-outlet and toggle global loading progress bar', async () => {
    const fixture = TestBed.createComponent(App);
    const loadingService = TestBed.inject(LoadingService);
    fixture.detectChanges();
    await fixture.whenStable();

    const compiled = fixture.nativeElement as HTMLElement;
    expect(compiled.querySelector('router-outlet')).not.toBeNull();
    expect(compiled.querySelector('[role="progressbar"].global-loading-bar')).toBeNull();

    loadingService.start();
    fixture.detectChanges();
    expect(compiled.querySelector('[role="progressbar"].global-loading-bar')).not.toBeNull();

    loadingService.stop();
    fixture.detectChanges();
    expect(compiled.querySelector('[role="progressbar"].global-loading-bar')).toBeNull();
  });
});
