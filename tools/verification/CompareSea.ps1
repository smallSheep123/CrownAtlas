# Windows PowerShell. Use two untouched RunSurvey -Route seasample -Distance 6
# screenshots directories, e.g. -Before .localbuild/atlas-qa-fair14/screenshots
# -After .localbuild/atlas-qa-ocean14/screenshots. Both captures must have
# matching game options, view, lighting and dimensions. No image is written.
param(
    [Parameter(Mandatory=$true,Position=0)][string]$Before,
    [Parameter(Mandatory=$true,Position=1)][string]$After
)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
if (!('CrownAtlas.SeaSample' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
namespace CrownAtlas {
    public sealed class SeaSample {
        readonly double[] residual;
        public readonly double Sigma, OutlierPercent, SharpEdgePercent;
        // Remove the broad horizontal light/fog gradient, leaving short waves
        // and grid artefacts. The caller includes four sigma of real margin.
        public const int Radius=44;
        public SeaSample(byte[] bgra,int width,int height) {
            int span=width+2*Radius;
            var weights=new double[2*Radius+1];
            double total=0;
            for(int i=-Radius;i<=Radius;i++) {
                weights[i+Radius]=Math.Exp(-i*i/(2.0*11*11));
                total+=weights[i+Radius];
            }
            residual=new double[width*height];
            var row=new double[span];
            int outside=0,edges=0;
            double sum=0,squares=0;
            for(int y=0;y<height;y++) {
                for(int x=0;x<span;x++) {
                    int j=4*(y*span+x);
                    row[x]=(bgra[j]+bgra[j+1]+bgra[j+2])/3.0;
                }
                for(int x=0;x<width;x++) {
                    double blur=0;
                    for(int j=0;j<weights.Length;j++)blur+=weights[j]*row[x+j];
                    double d=row[x+Radius]-blur/total;
                    residual[y*width+x]=d;
                    sum+=d;
                    squares+=d*d;
                    if(Math.Abs(d)>12)outside++;
                    // Independent check, using adjacent raw pixels without any filter.
                    if(x>0&&Math.Abs(row[x+Radius]-row[x+Radius-1])>20)edges++;
                }
            }
            int n=residual.Length;
            Sigma=Math.Sqrt(Math.Max(0,squares/n-(sum/n)*(sum/n)));
            OutlierPercent=100.0*outside/n;
            SharpEdgePercent=100.0*edges/((width-1)*height);
            if(Sigma<0.001)throw new ArgumentException("Flat capture, check the camera and chunk loading");
        }
        public double Difference(SeaSample other) {
            double sum=0;
            for(int i=0;i<residual.Length;i++)sum+=Math.Abs(residual[i]-other.residual[i]);
            return sum/residual.Length;
        }
    }
}
'@
}
function Read-SeaSample([string]$Root,[string]$View) {
    $file=Join-Path $Root "atlas-sky_seasample_$View.png"
    $image=[Drawing.Bitmap]::new((Resolve-Path -LiteralPath $file).ProviderPath)
    try {
        if ($image.Width -ne 1600 -or $image.Height -ne 900) { throw "Expected 1600x900: $file" }
        # Fixed regions exclude the coastline, sky, deck and the far fog bank.
        if ($View -eq 'near') { $x,$y,$w,$h=400,630,700,165 }
        else { $x,$y,$w,$h=470,465,1010,56 }
        $r=[CrownAtlas.SeaSample]::Radius
        $rect=[Drawing.Rectangle]::new(($x-$r),$y,($w+2*$r),$h)
        $data=$image.LockBits($rect,[Drawing.Imaging.ImageLockMode]::ReadOnly,[Drawing.Imaging.PixelFormat]::Format32bppArgb)
        try {
            $line=4*$rect.Width
            $pixels=[byte[]]::new($line*$h)
            for ($i=0;$i -lt $h;$i++) {
                $start=[IntPtr]::Add($data.Scan0,$i*$data.Stride)
                [Runtime.InteropServices.Marshal]::Copy($start,$pixels,$line*$i,$line)
            }
        } finally { $image.UnlockBits($data) }
        [CrownAtlas.SeaSample]::new($pixels,$w,$h)
    } finally { $image.Dispose() }
}
function Measure-SeaViews([string]$Root) {
    $frames=foreach ($key in 'offing','again','shift') { Read-SeaSample $Root $key }
    $near=Read-SeaSample $Root 'near'
    # Motion is a pairwise image difference, not a frame rate or temporal
    # flicker frequency. StaticDifference includes the animated water itself.
    [ordered]@{
        Directory=$Root
        OutlierPercent=@($frames | ForEach-Object { [Math]::Round($_.OutlierPercent,4) })
        SharpEdgePercent=@($frames | ForEach-Object { [Math]::Round($_.SharpEdgePercent,4) })
        StaticDifference=[Math]::Round($frames[0].Difference($frames[1]),4)
        HalfMetreDifference=[Math]::Round($frames[0].Difference($frames[2]),4)
        NearSigma=[Math]::Round($near.Sigma,4)
    }
}
[ordered]@{
    FarViews='offing,again,shift'
    Units='RGB mean (0-255), abs(horizontal residual)>12, abs(adjacent raw pixel difference)>20'
    Before=Measure-SeaViews $Before
    After=Measure-SeaViews $After
} | ConvertTo-Json -Depth 4
