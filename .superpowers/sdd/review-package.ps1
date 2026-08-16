param(
    [Parameter(Mandatory = $true)][string]$Base,
    [Parameter(Mandatory = $true)][string]$Head,
    [Parameter(Mandatory = $true)][string]$OutFile
)

$content = @(
    "# Review package: $Base..$Head"
    ""
    "## Commits"
    (git log --oneline "$Base..$Head")
    ""
    "## Files changed"
    (git diff --stat "$Base..$Head")
    ""
    "## Diff"
    (git diff -U10 "$Base..$Head")
)

[System.IO.File]::WriteAllLines($OutFile, $content, [System.Text.UTF8Encoding]::new($false))
Write-Output $OutFile
