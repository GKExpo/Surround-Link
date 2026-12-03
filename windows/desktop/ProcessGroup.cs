using System;
using System.ComponentModel;
using System.Diagnostics;
using System.Runtime.InteropServices;
namespace SurroundLink {
 static class ProcessGroup {
    [StructLayout(LayoutKind.Sequential)] struct Limits {
        public long ProcessTime, JobTime; public uint Flags;
        public UIntPtr Min,Max; public uint Count; public UIntPtr Affinity; public uint Priority,Scheduling;
    }
    [StructLayout(LayoutKind.Sequential)] struct JobInfo {
        public Limits Basic; public ulong Read,Write,Other,ReadBytes,WriteBytes,OtherBytes;
        public UIntPtr ProcessMemory,JobMemory,PeakProcess,PeakJob;
    }
    [DllImport("kernel32",SetLastError=true)]static extern IntPtr CreateJobObject(IntPtr attrs,string name);
    [DllImport("kernel32",SetLastError=true)]static extern bool SetInformationJobObject(IntPtr job,int type,ref JobInfo info,int size);
    [DllImport("kernel32",SetLastError=true)]static extern bool AssignProcessToJobObject(IntPtr job,IntPtr proc);
    static readonly IntPtr job;
    static ProcessGroup(){job=CreateJobObject(IntPtr.Zero,null);var info=new JobInfo();info.Basic.Flags=0x2000;if(job==IntPtr.Zero||!SetInformationJobObject(job,9,ref info,Marshal.SizeOf(typeof(JobInfo))))throw new Win32Exception();}
    public static void Own(Process p){if(!AssignProcessToJobObject(job,p.Handle))throw new Win32Exception();}
 }
}
