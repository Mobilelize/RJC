	.def	@feat.00;
	.scl	3;
	.type	0;
	.endef
	.globl	@feat.00
@feat.00 = 0
	.intel_syntax noprefix
	.file	"m.6777944024a34e10-cgu.00"
	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1abi;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1abi,unique,0
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1abi
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1abi:
	mov	eax, 2
	ret

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1adopt;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1adopt,unique,1
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1adopt
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1adopt:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1adopt
	sub	rsp, 296
	.seh_stackalloc 296
	.seh_endprologue
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.0]
	mov	qword ptr [rsp + 32], rax
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.1]
	mov	qword ptr [rsp + 40], rax
	lea	r8, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1abi]
	mov	qword ptr [rsp + 48], r8
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.2]
	mov	qword ptr [rsp + 56], r8
	mov	qword ptr [rsp + 64], rax
	lea	r8, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built]
	mov	qword ptr [rsp + 72], r8
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.3]
	mov	qword ptr [rsp + 80], r9
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.4]
	mov	qword ptr [rsp + 88], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec]
	mov	qword ptr [rsp + 96], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.5]
	mov	qword ptr [rsp + 104], r10
	mov	qword ptr [rsp + 112], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque]
	mov	qword ptr [rsp + 120], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.6]
	mov	qword ptr [rsp + 128], r10
	mov	qword ptr [rsp + 136], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked]
	mov	qword ptr [rsp + 144], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.7]
	mov	qword ptr [rsp + 152], r10
	mov	qword ptr [rsp + 160], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap]
	mov	qword ptr [rsp + 168], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.8]
	mov	qword ptr [rsp + 176], r10
	mov	qword ptr [rsp + 184], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap]
	mov	qword ptr [rsp + 192], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.9]
	mov	qword ptr [rsp + 200], r10
	mov	qword ptr [rsp + 208], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap]
	mov	qword ptr [rsp + 216], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.10]
	mov	qword ptr [rsp + 224], r10
	mov	qword ptr [rsp + 232], r9
	lea	r10, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap]
	mov	qword ptr [rsp + 240], r10
	lea	r10, [rip + anon.f70445cad79adf6c0f912f891859e773.11]
	mov	qword ptr [rsp + 248], r10
	mov	qword ptr [rsp + 256], rax
	mov	qword ptr [rsp + 264], r8
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.12]
	mov	qword ptr [rsp + 272], rax
	mov	qword ptr [rsp + 280], r9
	lea	rax, [rip + Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1style]
	mov	qword ptr [rsp + 288], rax
	mov	rax, qword ptr [rcx]
	lea	r8, [rsp + 32]
	mov	r9d, 11
	call	qword ptr [rax + 1720]
	cdqe
	.seh_startepilogue
	add	rsp, 296
	.seh_endepilogue
	ret
	.seh_endproc

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built,unique,2
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built:
	mov	eax, 3
	ret

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque,unique,3
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
.Lfunc_begin0:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_deque_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp0:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp1:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque,unique,3
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB3_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end0:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque,unique,3
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque,unique,0
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque:
	.long	.Lfunc_begin0@IMGREL
	.long	-1
	.long	.Ltmp0@IMGREL+1
	.long	0
	.long	.Ltmp1@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1deque,unique,3

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap,unique,4
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
.Lfunc_begin1:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_fastMap_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp2:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp3:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap,unique,4
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB4_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end1:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap,unique,4
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap,unique,1
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap:
	.long	.Lfunc_begin1@IMGREL
	.long	-1
	.long	.Ltmp2@IMGREL+1
	.long	0
	.long	.Ltmp3@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1fastMap,unique,4

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap,unique,5
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
.Lfunc_begin2:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_hashMap_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp4:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp5:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap,unique,5
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB5_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end2:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap,unique,5
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap,unique,2
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap:
	.long	.Lfunc_begin2@IMGREL
	.long	-1
	.long	.Ltmp4@IMGREL+1
	.long	0
	.long	.Ltmp5@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1hashMap,unique,5

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap,unique,6
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
.Lfunc_begin3:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_heap_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp6:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp7:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap,unique,6
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB6_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end3:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap,unique,6
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap,unique,3
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap:
	.long	.Lfunc_begin3@IMGREL
	.long	-1
	.long	.Ltmp6@IMGREL+1
	.long	0
	.long	.Ltmp7@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1heap,unique,6

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked,unique,7
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
.Lfunc_begin4:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_linked_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp8:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp9:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked,unique,7
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB7_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end4:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked,unique,7
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked,unique,4
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked:
	.long	.Lfunc_begin4@IMGREL
	.long	-1
	.long	.Ltmp8@IMGREL+1
	.long	0
	.long	.Ltmp9@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1linked,unique,7

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1style;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1style,unique,8
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1style
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1style:
	mov	qword ptr [rip + _ZN1m13RJC_JNI_STYLE17hbdfa982fe0fab885E.0], r8
	xor	eax, eax
	ret

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap,unique,9
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
.Lfunc_begin5:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_treeMap_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp10:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp11:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap,unique,9
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB9_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end5:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap,unique,9
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap,unique,5
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap:
	.long	.Lfunc_begin5@IMGREL
	.long	-1
	.long	.Ltmp10@IMGREL+1
	.long	0
	.long	.Ltmp11@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1treeMap,unique,9

	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec,unique,10
	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec
	.p2align	4
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
.Lfunc_begin6:
.seh_proc Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rsp + 48]
	.seh_setframe rbp, 48
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rdx, r8
	mov	rsi, rcx
	lea	rcx, [rbp - 16]
	call	__rjc_vec_checked_scalar
	mov	rdx, qword ptr [rbp - 16]
	mov	r8, qword ptr [rbp - 8]
.Ltmp12:
	mov	rcx, rsi
	call	_ZN1m16__rjc_jni_result17h816252105859ebbdE
.Ltmp13:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec,unique,10
	.seh_endproc
	.def	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@4HA":
.seh_proc "?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB10_2:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 48]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end6:
	.seh_handlerdata
	.long	$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec,unique,10
	.seh_endproc
	.section	.xdata,"dr",associative,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec,unique,6
	.p2align	2, 0x0
$cppxdata$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
	.long	429065506
	.long	2
	.long	$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
	.long	1
	.long	$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
	.long	4
	.long	$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
	.long	48
	.long	0
	.long	1
$stateUnwindMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
	.long	-1
	.long	0
	.long	-1
	.long	0
$tryMap$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
	.long	0
	.long	0
	.long	1
	.long	1
	.long	$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@IMGREL
$handlerMap$0$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
	.long	64
	.long	0
	.long	0
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@4HA"@IMGREL
	.long	72
$ip2state$Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec:
	.long	.Lfunc_begin6@IMGREL
	.long	-1
	.long	.Ltmp12@IMGREL+1
	.long	0
	.long	.Ltmp13@IMGREL+1
	.long	-1
	.long	"?catch$2@?0?Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec@4HA"@IMGREL
	.long	1
	.section	.text,"xr",one_only,Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1vec,unique,10

	.def	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E,unique,11
	.p2align	4
_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E:
	ret

	.def	_ZN1m16__rjc_jni_result17h816252105859ebbdE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.p2align	4
_ZN1m16__rjc_jni_result17h816252105859ebbdE:
.Lfunc_begin7:
.seh_proc _ZN1m16__rjc_jni_result17h816252105859ebbdE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 264
	.seh_stackalloc 264
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 128], -2
	mov	qword ptr [rbp - 80], rdx
	mov	qword ptr [rbp - 72], r8
	test	r8, r8
	je	.LBB12_27
	mov	rsi, rcx
	mov	rax, qword ptr [rip + _ZN1m13RJC_JNI_STYLE17hbdfa982fe0fab885E.0]
	lea	rcx, [r8 - 1]
	cmp	rcx, 5
	ja	.LBB12_3
	lea	r8, [rip + .LJTI12_0]
	movsxd	rcx, dword ptr [r8 + 4*rcx]
	add	rcx, r8
	jmp	rcx
.LBB12_7:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 9
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_6
	movabs	rcx, 8243128972865577007
	mov	qword ptr [rax], rcx
	mov	byte ptr [rax + 8], 111
	mov	qword ptr [rbp + 64], 9
	mov	qword ptr [rbp + 72], rax
	mov	qword ptr [rbp + 80], 9
	jmp	.LBB12_9
.LBB12_104:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 47
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_103
	vmovups	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.39+15]
	vmovups	ymmword ptr [rax + 15], ymm0
	vmovups	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.39]
	vmovups	ymmword ptr [rax], ymm0
	mov	qword ptr [rbp + 64], 47
	mov	qword ptr [rbp + 72], rax
	mov	qword ptr [rbp + 80], 47
	mov	r8d, 18
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.40]
	jmp	.LBB12_10
.LBB12_91:
	test	al, 2
	jne	.LBB12_92
	mov	rdi, rdx
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	r14, rdi
	test	rdi, rdi
	js	.LBB12_79
	mov	r15d, 19
	mov	ecx, 19
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_78
	mov	rbx, rax
	mov	qword ptr [rbp + 88], 19
	mov	qword ptr [rbp + 96], rax
	mov	qword ptr [rbp + 104], 0
	xor	edi, edi
	jmp	.LBB12_82
.LBB12_94:
	test	rdx, rdx
	js	.LBB12_98
	lea	rax, [rbp - 80]
	mov	qword ptr [rbp + 88], rax
	lea	rax, [rip + _ZN4core3fmt3num3imp52_$LT$impl$u20$core..fmt..Display$u20$for$u20$i64$GT$3fmt17h94c4f31f7bcf97b4E]
	mov	qword ptr [rbp + 96], rax
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.32]
	lea	rcx, [rbp - 32]
	lea	r8, [rbp + 88]
	call	_ZN5alloc3fmt6format12format_inner17hac30b8dab5583294E
	jmp	.LBB12_96
.LBB12_58:
	test	al, 1
	jne	.LBB12_59
	mov	dword ptr [rbp + 36], edx
	shr	rdx, 32
	mov	dword ptr [rbp - 8], edx
	lea	rax, [rbp + 36]
	mov	qword ptr [rbp + 88], rax
	lea	rax, [rip + _ZN4core3fmt3num3imp52_$LT$impl$u20$core..fmt..Display$u20$for$u20$i32$GT$3fmt17h41375e3d13be0c2cE]
	mov	qword ptr [rbp + 96], rax
	lea	rcx, [rbp - 8]
	mov	qword ptr [rbp + 104], rcx
	mov	qword ptr [rbp + 112], rax
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.29]
	lea	rcx, [rbp - 64]
	lea	r8, [rbp + 88]
	call	_ZN5alloc3fmt6format12format_inner17hac30b8dab5583294E
	jmp	.LBB12_71
.LBB12_4:
	cmp	rdx, 3
	jae	.LBB12_5
	lea	rax, [rip + switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE]
	mov	rdi, qword ptr [rax + 8*rdx]
	lea	rax, [rip + switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel]
	movsxd	rbx, dword ptr [rax + 4*rdx]
	add	rbx, rax
	jmp	.LBB12_101
.LBB12_3:
	mov	qword ptr [rbp - 8], r8
	lea	rax, [rbp - 8]
	mov	qword ptr [rbp + 88], rax
	lea	rax, [rip + _ZN4core3fmt3num3imp52_$LT$impl$u20$core..fmt..Display$u20$for$u20$i64$GT$3fmt17h94c4f31f7bcf97b4E]
	mov	qword ptr [rbp + 96], rax
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.41]
	lea	rcx, [rbp + 64]
	lea	r8, [rbp + 88]
	call	_ZN5alloc3fmt6format12format_inner17hac30b8dab5583294E
	mov	r8d, 31
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.42]
	jmp	.LBB12_10
.LBB12_92:
	movabs	rax, -9223372036854775808
	mov	qword ptr [rbp + 64], rax
	jmp	.LBB12_93
.LBB12_59:
	mov	rdi, rdx
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	r14, rdi
	test	edi, edi
	js	.LBB12_63
	mov	r15d, 10
	mov	ecx, 10
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_61
	mov	rbx, rax
	mov	qword ptr [rbp + 88], 10
	mov	qword ptr [rbp + 96], rax
	mov	qword ptr [rbp + 104], 0
	xor	edi, edi
	jmp	.LBB12_66
.LBB12_5:
	lea	rbx, [rip + anon.f70445cad79adf6c0f912f891859e773.38]
	mov	edi, 54
.LBB12_101:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	edx, 1
	mov	rcx, rdi
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_108
	mov	r14, rax
	mov	rcx, rax
	mov	rdx, rbx
	mov	r8, rdi
	call	memcpy
	mov	qword ptr [rbp + 64], rdi
	mov	qword ptr [rbp + 72], r14
	mov	qword ptr [rbp + 80], rdi
.LBB12_9:
	mov	r8d, 29
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.28]
	jmp	.LBB12_10
.LBB12_98:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 28
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_97
	vmovups	xmm0, xmmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.33+12]
	vmovups	xmmword ptr [rax + 12], xmm0
	vmovups	xmm0, xmmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.33]
	vmovups	xmmword ptr [rax], xmm0
	mov	qword ptr [rbp - 32], 28
	mov	qword ptr [rbp - 24], rax
	mov	qword ptr [rbp - 16], 28
.LBB12_96:
	mov	rax, qword ptr [rbp - 16]
	mov	qword ptr [rbp + 80], rax
	mov	rax, qword ptr [rbp - 32]
	mov	qword ptr [rbp + 64], rax
	mov	rax, qword ptr [rbp - 24]
	mov	qword ptr [rbp + 72], rax
	mov	r8d, 26
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.34]
	jmp	.LBB12_10
.LBB12_79:
	mov	r15d, 20
	mov	edi, 1
	mov	ecx, 20
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_80
	mov	rbx, rax
	mov	qword ptr [rbp + 88], 20
	mov	qword ptr [rbp + 96], rax
	mov	byte ptr [rax], 45
	mov	qword ptr [rbp + 104], 1
.LBB12_82:
	mov	rcx, r14
	neg	rcx
	cmovs	rcx, r14
	mov	byte ptr [rbp + 126], 1
.Ltmp16:
	lea	rdx, [rbp - 8]
	mov	r8d, 19
	call	_ZN4core3fmt3num3imp21_$LT$impl$u20$u64$GT$4_fmt17hcc147494127d5879E
.Ltmp17:
	mov	r14, rdx
	sub	r15, rdi
	cmp	rdx, r15
	ja	.LBB12_84
.LBB12_86:
	add	rbx, rdi
	mov	rcx, rbx
	mov	rdx, rax
	mov	r8, r14
	call	memcpy
	lea	rax, [r14 + rdi]
	mov	qword ptr [rbp + 80], rax
	vmovups	xmm0, xmmword ptr [rbp + 88]
	vmovaps	xmmword ptr [rbp + 64], xmm0
.LBB12_93:
	mov	r8d, 36
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.31]
	jmp	.LBB12_10
.LBB12_63:
	mov	r15d, 11
	mov	edi, 1
	mov	ecx, 11
	mov	edx, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB12_64
	mov	rbx, rax
	mov	qword ptr [rbp + 88], 11
	mov	qword ptr [rbp + 96], rax
	mov	byte ptr [rax], 45
	mov	qword ptr [rbp + 104], 1
.LBB12_66:
	mov	ecx, r14d
	neg	ecx
	cmovs	ecx, r14d
	mov	byte ptr [rbp + 127], 1
.Ltmp24:
	lea	rdx, [rbp - 8]
	mov	r8d, 10
	call	_ZN4core3fmt3num3imp21_$LT$impl$u20$u32$GT$4_fmt17h4d42cb8a78e88aaaE
.Ltmp25:
	mov	r14, rdx
	sub	r15, rdi
	cmp	rdx, r15
	ja	.LBB12_68
.LBB12_70:
	add	rbx, rdi
	mov	rcx, rbx
	mov	rdx, rax
	mov	r8, r14
	call	memcpy
	lea	rax, [r14 + rdi]
	mov	qword ptr [rbp - 48], rax
	vmovups	xmm0, xmmword ptr [rbp + 88]
	vmovaps	xmmword ptr [rbp - 64], xmm0
.LBB12_71:
	mov	rax, qword ptr [rbp - 48]
	mov	qword ptr [rbp + 80], rax
	vmovaps	xmm0, xmmword ptr [rbp - 64]
	vmovaps	xmmword ptr [rbp + 64], xmm0
	mov	r8d, 40
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.30]
.LBB12_10:
	mov	rax, qword ptr [rsi]
	mov	r15, qword ptr [rax + 48]
	mov	r14, qword ptr [rax + 112]
	mov	byte ptr [rbp + 125], 1
.Ltmp30:
	lea	rcx, [rbp + 88]
	vzeroupper
	call	_ZN72_$LT$$RF$str$u20$as$u20$alloc..ffi..c_str..CString..new..SpecNewImpl$GT$13spec_new_impl17h708dafff2e533fa0E
.Ltmp31:
	mov	rdi, qword ptr [rbp + 88]
	mov	rax, rdi
	neg	rax
	jno	.LBB12_12
	mov	r12, qword ptr [rbp + 96]
	mov	r13, qword ptr [rbp + 104]
	jmp	.LBB12_17
.LBB12_12:
.Ltmp32:
	call	_ZN69_$LT$alloc..ffi..c_str..CString$u20$as$u20$core..default..Default$GT$7default17h0f7c0f58f0d1fe1dE
.Ltmp33:
	mov	r12, rax
	mov	r13, rdx
	test	rdi, rdi
	je	.LBB12_17
	mov	rcx, qword ptr [rbp + 96]
	mov	r8d, 1
	mov	rdx, rdi
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_17:
	mov	rcx, qword ptr [rbp + 64]
	mov	rax, rcx
	neg	rax
	jno	.LBB12_28
	xor	edi, edi
	jmp	.LBB12_19
.LBB12_28:
	mov	r8, qword ptr [rbp + 72]
	mov	rdi, qword ptr [rbp + 80]
	cmp	rdi, 15
	mov	qword ptr [rbp + 56], r12
	mov	qword ptr [rbp + 48], r13
	mov	qword ptr [rbp + 40], rcx
	mov	qword ptr [rbp + 16], r8
	ja	.LBB12_31
	test	rdi, rdi
	je	.LBB12_30
	xor	eax, eax
	xor	edx, edx
	.p2align	4
.LBB12_37:
	cmp	byte ptr [r8 + rdx], 0
	je	.LBB12_38
	inc	rdx
	cmp	rdi, rdx
	jne	.LBB12_37
	mov	rdx, rdi
	test	al, 1
	jne	.LBB12_48
	jmp	.LBB12_34
.LBB12_31:
	mov	byte ptr [rbp + 124], 0
.Ltmp34:
	xor	ecx, ecx
	mov	rdx, r8
	mov	r8, rdi
	call	_ZN4core5slice6memchr14memchr_aligned17h536dbabf5bbee887E
.Ltmp35:
	mov	rcx, qword ptr [rbp + 40]
	mov	r8, qword ptr [rbp + 16]
	test	al, 1
	jne	.LBB12_48
	jmp	.LBB12_34
.LBB12_30:
	xor	edx, edx
	xor	eax, eax
	test	al, 1
	je	.LBB12_34
.LBB12_48:
	mov	qword ptr [rbp + 24], r15
	mov	r15, r14
	mov	qword ptr [rbp + 88], rcx
	mov	r14, r8
	mov	qword ptr [rbp + 96], r8
	mov	qword ptr [rbp + 104], rdi
	mov	qword ptr [rbp + 112], rdx
.Ltmp38:
	mov	r12, rcx
	call	_ZN69_$LT$alloc..ffi..c_str..CString$u20$as$u20$core..default..Default$GT$7default17h0f7c0f58f0d1fe1dE
.Ltmp39:
	mov	rdi, rax
	mov	rbx, rdx
	test	r12, r12
	mov	r13, qword ptr [rbp + 48]
	je	.LBB12_50
	mov	rdx, r12
	mov	r8d, 1
	mov	rcx, r14
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_50:
	mov	r12, qword ptr [rbp + 56]
	mov	r14, r15
	mov	r15, qword ptr [rbp + 24]
	jmp	.LBB12_19
.LBB12_38:
	mov	eax, 1
	test	al, 1
	jne	.LBB12_48
.LBB12_34:
	mov	qword ptr [rbp + 88], rcx
	mov	qword ptr [rbp + 96], r8
	mov	qword ptr [rbp + 104], rdi
	mov	byte ptr [rbp + 124], 1
.Ltmp36:
	lea	rcx, [rbp + 88]
	call	_ZN5alloc3ffi5c_str7CString19_from_vec_unchecked17h8db911ce22049aedE
.Ltmp37:
	mov	rdi, rax
	mov	rbx, rdx
	mov	r12, qword ptr [rbp + 56]
	mov	r13, qword ptr [rbp + 48]
.LBB12_19:
	mov	rcx, rsi
	mov	rdx, r12
	call	r15
	test	rax, rax
	je	.LBB12_21
	mov	rcx, rsi
	mov	rdx, rax
	mov	r8, rdi
	call	r14
.LBB12_21:
	test	rdi, rdi
	je	.LBB12_24
	mov	byte ptr [rdi], 0
	test	rbx, rbx
	je	.LBB12_24
	mov	r8d, 1
	mov	rcx, rdi
	mov	rdx, rbx
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_24:
	mov	byte ptr [r12], 0
	test	r13, r13
	je	.LBB12_26
	mov	r8d, 1
	mov	rcx, r12
	mov	rdx, r13
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_26:
	xor	edx, edx
.LBB12_27:
	mov	rax, rdx
	.seh_startepilogue
	add	rsp, 264
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB12_84:
	mov	byte ptr [rbp + 126], 1
.Ltmp18:
	mov	qword ptr [rsp + 32], 1
	lea	rcx, [rbp + 88]
	mov	r9d, 1
	mov	rdx, rdi
	mov	r8, r14
	mov	rdi, rax
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E
.Ltmp19:
	mov	rax, rdi
	mov	rbx, qword ptr [rbp + 96]
	mov	rdi, qword ptr [rbp + 104]
	jmp	.LBB12_86
.LBB12_68:
	mov	byte ptr [rbp + 127], 1
.Ltmp26:
	mov	qword ptr [rsp + 32], 1
	lea	rcx, [rbp + 88]
	mov	r9d, 1
	mov	rdx, rdi
	mov	r8, r14
	mov	rdi, rax
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$7reserve21do_reserve_and_handle17h7ee5951a799e94f8E
.Ltmp27:
	mov	rax, rdi
	mov	rbx, qword ptr [rbp + 96]
	mov	rdi, qword ptr [rbp + 104]
	jmp	.LBB12_70
.LBB12_103:
	mov	ecx, 1
	mov	edx, 47
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.LBB12_6:
	mov	ecx, 1
	mov	edx, 9
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.LBB12_108:
	mov	ecx, 1
	mov	rdx, rdi
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.LBB12_97:
	mov	ecx, 1
	mov	edx, 28
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.LBB12_78:
	mov	byte ptr [rbp + 126], 0
.Ltmp14:
	mov	ecx, 1
	mov	edx, 19
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.Ltmp15:
	jmp	.LBB12_62
.LBB12_61:
	mov	byte ptr [rbp + 127], 0
.Ltmp22:
	mov	ecx, 1
	mov	edx, 10
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.Ltmp23:
	jmp	.LBB12_62
.LBB12_80:
	mov	byte ptr [rbp + 126], 0
.Ltmp20:
	mov	ecx, 1
	mov	edx, 20
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.Ltmp21:
	jmp	.LBB12_62
.LBB12_64:
	mov	byte ptr [rbp + 127], 0
.Ltmp28:
	mov	ecx, 1
	mov	edx, 11
	call	_ZN5alloc7raw_vec12handle_error17hb28893f19564eb11E
.Ltmp29:
.LBB12_62:
	ud2
	.seh_handlerdata
	.long	$cppxdata$_ZN1m16__rjc_jni_result17h816252105859ebbdE@IMGREL
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$15@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$15@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$15@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_15:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	lea	rcx, [rbp + 88]
	call	_ZN4core3ptr105drop_in_place$LT$core..result..Result$LT$alloc..ffi..c_str..CString$C$alloc..ffi..c_str..NulError$GT$$GT$17h9e8a8a4a501b4a9dE
	mov	byte ptr [rbp + 125], 1
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$41@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$41@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$41@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_41:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	cmp	qword ptr [rbp + 40], 0
	je	.LBB12_43
	test	byte ptr [rbp + 124], 1
	jne	.LBB12_43
	mov	r8d, 1
	mov	rcx, qword ptr [rbp + 16]
	mov	rdx, qword ptr [rbp + 40]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_43:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$45@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$45@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$45@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_45:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp + 56]
	mov	byte ptr [rax], 0
	cmp	qword ptr [rbp + 48], 0
	je	.LBB12_47
	mov	r8d, 1
	mov	rcx, qword ptr [rbp + 56]
	mov	rdx, qword ptr [rbp + 48]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_47:
	mov	byte ptr [rbp + 125], 0
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$52@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$52@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$52@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_52:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	lea	rcx, [rbp + 88]
	call	_ZN4core3ptr105drop_in_place$LT$core..result..Result$LT$alloc..ffi..c_str..CString$C$alloc..ffi..c_str..NulError$GT$$GT$17h9e8a8a4a501b4a9dE
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$53@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$53@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$53@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_53:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	cmp	byte ptr [rbp + 125], 0
	je	.LBB12_56
	mov	rdx, qword ptr [rbp + 64]
	lea	rax, [2*rdx]
	test	rax, rax
	je	.LBB12_56
	mov	rcx, qword ptr [rbp + 72]
	mov	r8d, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_56:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$72@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$72@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$72@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_72:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	cmp	byte ptr [rbp + 127], 0
	je	.LBB12_75
	mov	rdx, qword ptr [rbp + 88]
	test	rdx, rdx
	je	.LBB12_75
	mov	rcx, qword ptr [rbp + 96]
	mov	r8d, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_75:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.def	"?dtor$87@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$87@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA":
.seh_proc "?dtor$87@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"
.LBB12_87:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	cmp	byte ptr [rbp + 126], 0
	je	.LBB12_90
	mov	rdx, qword ptr [rbp + 88]
	test	rdx, rdx
	je	.LBB12_90
	mov	rcx, qword ptr [rbp + 96]
	mov	r8d, 1
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB12_90:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end7:
	.section	.rdata,"dr",associative,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,13
	.p2align	2, 0x0
.LJTI12_0:
	.long	.LBB12_7-.LJTI12_0
	.long	.LBB12_58-.LJTI12_0
	.long	.LBB12_91-.LJTI12_0
	.long	.LBB12_94-.LJTI12_0
	.long	.LBB12_104-.LJTI12_0
	.long	.LBB12_4-.LJTI12_0
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,7
	.p2align	2, 0x0
$cppxdata$_ZN1m16__rjc_jni_result17h816252105859ebbdE:
	.long	429065506
	.long	7
	.long	$stateUnwindMap$_ZN1m16__rjc_jni_result17h816252105859ebbdE@IMGREL
	.long	0
	.long	0
	.long	19
	.long	$ip2state$_ZN1m16__rjc_jni_result17h816252105859ebbdE@IMGREL
	.long	256
	.long	0
	.long	1
$stateUnwindMap$_ZN1m16__rjc_jni_result17h816252105859ebbdE:
	.long	-1
	.long	"?dtor$53@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	0
	.long	"?dtor$45@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	1
	.long	"?dtor$52@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	1
	.long	"?dtor$41@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	0
	.long	"?dtor$15@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	-1
	.long	"?dtor$72@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
	.long	-1
	.long	"?dtor$87@?0?_ZN1m16__rjc_jni_result17h816252105859ebbdE@4HA"@IMGREL
$ip2state$_ZN1m16__rjc_jni_result17h816252105859ebbdE:
	.long	.Lfunc_begin7@IMGREL
	.long	-1
	.long	.Ltmp16@IMGREL+1
	.long	6
	.long	.Ltmp17@IMGREL+1
	.long	-1
	.long	.Ltmp24@IMGREL+1
	.long	5
	.long	.Ltmp25@IMGREL+1
	.long	-1
	.long	.Ltmp30@IMGREL+1
	.long	0
	.long	.Ltmp32@IMGREL+1
	.long	4
	.long	.Ltmp34@IMGREL+1
	.long	3
	.long	.Ltmp38@IMGREL+1
	.long	2
	.long	.Ltmp36@IMGREL+1
	.long	3
	.long	.Ltmp37@IMGREL+1
	.long	-1
	.long	.Ltmp18@IMGREL+1
	.long	6
	.long	.Ltmp26@IMGREL+1
	.long	5
	.long	.Ltmp27@IMGREL+1
	.long	-1
	.long	.Ltmp14@IMGREL+1
	.long	6
	.long	.Ltmp22@IMGREL+1
	.long	5
	.long	.Ltmp20@IMGREL+1
	.long	6
	.long	.Ltmp28@IMGREL+1
	.long	5
	.long	.Ltmp29@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,12

	.def	_ZN1m3gen17h087dc10b1119ddfaE;
	.scl	3;
	.type	32;
	.endef
	.globl	__xmm@955079e13e66965376217b599e5993bd
	.section	.rdata,"dr",discard,__xmm@955079e13e66965376217b599e5993bd
	.p2align	4, 0x0
__xmm@955079e13e66965376217b599e5993bd:
	.byte	189
	.byte	147
	.byte	89
	.byte	158
	.byte	89
	.byte	123
	.byte	33
	.byte	118
	.byte	83
	.byte	150
	.byte	102
	.byte	62
	.byte	225
	.byte	121
	.byte	80
	.byte	149
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.p2align	4
_ZN1m3gen17h087dc10b1119ddfaE:
.Lfunc_begin8:
.seh_proc _ZN1m3gen17h087dc10b1119ddfaE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 112
	.seh_stackalloc 112
	lea	rbp, [rsp + 112]
	.seh_setframe rbp, 112
	.seh_endprologue
	mov	qword ptr [rbp - 16], -2
	mov	esi, ecx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB13_1
.LBB13_2:
.Ltmp40:
	lea	rcx, [rbp - 48]
	mov	edx, esi
	call	_ZN1m9rjc_deque17haeb9b4f0bb613c19E
.Ltmp41:
	mov	rsi, qword ptr [rbp - 48]
	mov	rax, qword ptr [rbp - 40]
	cmp	esi, 6
	jne	.LBB13_20
.LBB13_15:
	.seh_startepilogue
	add	rsp, 112
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
.LBB13_1:
	mov	byte ptr [rbp - 64], 1
	lea	rax, [rbp - 64]
	mov	qword ptr [rbp - 48], rax
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.59]
	lea	r8, [rbp - 48]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
	jmp	.LBB13_2
.LBB13_11:
$ehgcr_13_11:
.Ltmp46:
	lea	rcx, [rbp - 64]
	mov	rdx, qword ptr [rbp - 32]
	mov	rax, qword ptr [rbp - 24]
	call	qword ptr [rax + 24]
.Ltmp47:
	vmovdqa	xmm0, xmmword ptr [rbp - 64]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB13_16
	mov	rcx, qword ptr [rbp - 32]
	mov	esi, dword ptr [rcx]
	mov	rdi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rax, rdi
	cmp	esi, 6
	je	.LBB13_15
.LBB13_20:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.43]
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.44]
	mov	edx, 14
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
.LBB13_16:
	mov	rax, qword ptr [rbp - 24]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB13_18
.Ltmp48:
	mov	rcx, qword ptr [rbp - 32]
	call	rax
.Ltmp49:
.LBB13_18:
	mov	rax, qword ptr [rbp - 24]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB13_20
	mov	rax, qword ptr [rbp - 24]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.43]
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.44]
	mov	edx, 14
	call	_ZN4core9panicking5panic17hf15e34450baf3f00E
	int3
	.seh_handlerdata
	.long	$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?catch$4@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$4@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?catch$4@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB13_4:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?catch$5@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$5@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?catch$5@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB13_5:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
	mov	rcx, qword ptr [rbp - 8]
.Ltmp44:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 32], rax
	mov	qword ptr [rbp - 24], rdx
.Ltmp45:
	lea	rax, [rip + .LBB13_11]
	.seh_startepilogue
	add	rsp, 48
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?catch$7@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$7@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?catch$7@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB13_7:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?catch$8@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$8@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?catch$8@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB13_8:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
.Ltmp42:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 32], rax
	mov	qword ptr [rbp - 24], rdx
.Ltmp43:
	lea	rax, [rip + .LBB13_11]
	.seh_startepilogue
	add	rsp, 48
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?dtor$10@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$10@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?dtor$10@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
.LBB13_10:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
	mov	rcx, qword ptr [rbp - 32]
	mov	rdx, qword ptr [rbp - 24]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 48
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.def	"?dtor$21@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$21@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA":
.seh_proc "?dtor$21@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"
.LBB13_21:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	sub	rsp, 48
	.seh_stackalloc 48
	lea	rbp, [rdx + 112]
	.seh_endprologue
	mov	rax, qword ptr [rbp - 24]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB13_23
	mov	rax, qword ptr [rbp - 24]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB13_23:
	nop
	.seh_startepilogue
	add	rsp, 48
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end8:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN1m3gen17h087dc10b1119ddfaE,unique,8
	.p2align	2, 0x0
$cppxdata$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	429065506
	.long	8
	.long	$stateUnwindMap$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.long	3
	.long	$tryMap$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.long	15
	.long	$ip2state$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.long	96
	.long	0
	.long	1
$stateUnwindMap$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	-1
	.long	0
	.long	-1
	.long	0
	.long	1
	.long	0
	.long	1
	.long	0
	.long	1
	.long	0
	.long	1
	.long	0
	.long	-1
	.long	"?dtor$10@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	-1
	.long	"?dtor$21@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
$tryMap$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	0
	.long	0
	.long	5
	.long	2
	.long	$handlerMap$0$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.long	2
	.long	2
	.long	3
	.long	1
	.long	$handlerMap$1$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
	.long	4
	.long	4
	.long	5
	.long	1
	.long	$handlerMap$2$_ZN1m3gen17h087dc10b1119ddfaE@IMGREL
$handlerMap$0$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	104
	.long	"?catch$5@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	88
	.long	64
	.long	0
	.long	0
	.long	"?catch$8@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	88
$handlerMap$1$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	64
	.long	0
	.long	0
	.long	"?catch$4@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	88
$handlerMap$2$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	64
	.long	0
	.long	0
	.long	"?catch$7@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	88
$ip2state$_ZN1m3gen17h087dc10b1119ddfaE:
	.long	.Lfunc_begin8@IMGREL
	.long	-1
	.long	.Ltmp40@IMGREL+1
	.long	0
	.long	.Ltmp41@IMGREL+1
	.long	-1
	.long	.Ltmp46@IMGREL+1
	.long	6
	.long	.Ltmp47@IMGREL+1
	.long	-1
	.long	.Ltmp48@IMGREL+1
	.long	7
	.long	.Ltmp49@IMGREL+1
	.long	-1
	.long	"?catch$4@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	3
	.long	"?catch$5@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	1
	.long	.Ltmp44@IMGREL+1
	.long	2
	.long	.Ltmp45@IMGREL+1
	.long	1
	.long	"?catch$7@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	5
	.long	"?catch$8@?0?_ZN1m3gen17h087dc10b1119ddfaE@4HA"@IMGREL
	.long	1
	.long	.Ltmp42@IMGREL+1
	.long	4
	.long	.Ltmp43@IMGREL+1
	.long	1
	.section	.text,"xr",one_only,_ZN1m3gen17h087dc10b1119ddfaE,unique,14

	.def	_ZN1m4hand17h3979915fcb6ae50dE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN1m4hand17h3979915fcb6ae50dE,unique,15
	.p2align	4
_ZN1m4hand17h3979915fcb6ae50dE:
.Lfunc_begin9:
.seh_proc _ZN1m4hand17h3979915fcb6ae50dE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 72
	.seh_stackalloc 72
	lea	rbp, [rsp + 64]
	.seh_setframe rbp, 64
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	qword ptr [rbp - 32], 0
	mov	qword ptr [rbp - 24], 4
	vxorps	xmm0, xmm0, xmm0
	vmovups	xmmword ptr [rbp - 16], xmm0
	test	ecx, ecx
	jle	.LBB14_1
	mov	edi, ecx
	mov	r15d, 1
	xor	r14d, r14d
	lea	rbx, [rbp - 32]
	xor	esi, esi
	jmp	.LBB14_6
	.p2align	4
.LBB14_11:
	dec	edi
	je	.LBB14_2
.LBB14_6:
	mov	rax, qword ptr [rbp - 32]
	cmp	r14, rax
	jne	.LBB14_9
.Ltmp50:
	mov	rcx, rbx
	call	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194
.Ltmp51:
	mov	rax, qword ptr [rbp - 32]
	mov	r14, qword ptr [rbp - 8]
.LBB14_9:
	imul	r15d, r15d, 1103515245
	add	r15d, 12345
	mov	ecx, r15d
	shr	ecx, 8
	lea	rdx, [r14 + 1]
	mov	qword ptr [rbp - 8], rdx
	add	r14, qword ptr [rbp - 16]
	cmp	r14, rax
	mov	edx, 0
	cmovae	rdx, rax
	sub	r14, rdx
	mov	rax, qword ptr [rbp - 24]
	mov	dword ptr [rax + 4*r14], ecx
	mov	r14, qword ptr [rbp - 8]
	cmp	r14, 1000
	jbe	.LBB14_11
	mov	rax, rsi
	shl	rax, 5
	sub	rax, rsi
	mov	rcx, qword ptr [rbp - 16]
	lea	rdx, [rcx + 1]
	mov	r8, qword ptr [rbp - 32]
	cmp	rdx, r8
	mov	edx, 0
	cmovae	rdx, r8
	mov	r8, qword ptr [rbp - 24]
	neg	rdx
	add	rdx, rcx
	inc	rdx
	mov	qword ptr [rbp - 16], rdx
	dec	r14
	mov	qword ptr [rbp - 8], r14
	movsxd	rsi, dword ptr [r8 + 4*rcx]
	add	rsi, rax
	jmp	.LBB14_11
.LBB14_2:
	mov	rdx, qword ptr [rbp - 32]
	test	rdx, rdx
	je	.LBB14_4
	mov	rcx, qword ptr [rbp - 24]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	jmp	.LBB14_4
.LBB14_1:
	xor	esi, esi
	xor	r14d, r14d
.LBB14_4:
	add	rsi, r14
	mov	rax, rsi
	.seh_startepilogue
	add	rsp, 72
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN1m4hand17h3979915fcb6ae50dE@IMGREL
	.section	.text,"xr",one_only,_ZN1m4hand17h3979915fcb6ae50dE,unique,15
	.seh_endproc
	.def	"?dtor$12@?0?_ZN1m4hand17h3979915fcb6ae50dE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$12@?0?_ZN1m4hand17h3979915fcb6ae50dE@4HA":
.seh_proc "?dtor$12@?0?_ZN1m4hand17h3979915fcb6ae50dE@4HA"
.LBB14_12:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 64]
	.seh_endprologue
	mov	rdx, qword ptr [rbp - 32]
	test	rdx, rdx
	je	.LBB14_14
	mov	rcx, qword ptr [rbp - 24]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB14_14:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end9:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m4hand17h3979915fcb6ae50dE,unique,15
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN1m4hand17h3979915fcb6ae50dE,unique,9
	.p2align	2, 0x0
$cppxdata$_ZN1m4hand17h3979915fcb6ae50dE:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN1m4hand17h3979915fcb6ae50dE@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN1m4hand17h3979915fcb6ae50dE@IMGREL
	.long	64
	.long	0
	.long	1
$stateUnwindMap$_ZN1m4hand17h3979915fcb6ae50dE:
	.long	-1
	.long	"?dtor$12@?0?_ZN1m4hand17h3979915fcb6ae50dE@4HA"@IMGREL
$ip2state$_ZN1m4hand17h3979915fcb6ae50dE:
	.long	.Lfunc_begin9@IMGREL
	.long	-1
	.long	.Ltmp50@IMGREL+1
	.long	0
	.long	.Ltmp51@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN1m4hand17h3979915fcb6ae50dE,unique,15

	.def	_ZN1m4main17h75aee98a3666cac9E;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN1m4main17h75aee98a3666cac9E,unique,16
	.globl	_ZN1m4main17h75aee98a3666cac9E
	.p2align	4
_ZN1m4main17h75aee98a3666cac9E:
.seh_proc _ZN1m4main17h75aee98a3666cac9E
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	lea	rsi, [rip + anon.f70445cad79adf6c0f912f891859e773.46]
	lea	rdi, [rip + _ZN1m4hand17h3979915fcb6ae50dE]
	mov	edx, 4
	mov	rcx, rsi
	mov	r8, rdi
	call	_ZN1m5quick17hb376ea45e26fe90bE
	lea	rbx, [rip + anon.f70445cad79adf6c0f912f891859e773.47]
	lea	r14, [rip + _ZN1m3gen17h087dc10b1119ddfaE]
	mov	edx, 3
	mov	rcx, rbx
	mov	r8, r14
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 4
	mov	rcx, rsi
	mov	r8, rdi
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 3
	mov	rcx, rbx
	mov	r8, r14
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 4
	mov	rcx, rsi
	mov	r8, rdi
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 3
	mov	rcx, rbx
	mov	r8, r14
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 4
	mov	rcx, rsi
	mov	r8, rdi
	call	_ZN1m5quick17hb376ea45e26fe90bE
	mov	edx, 3
	mov	rcx, rbx
	mov	r8, r14
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	.seh_endepilogue
	jmp	_ZN1m5quick17hb376ea45e26fe90bE
	.seh_endproc

	.def	_ZN1m5quick17hb376ea45e26fe90bE;
	.scl	3;
	.type	32;
	.endef
	.globl	__real@41086a0000000000
	.section	.rdata,"dr",discard,__real@41086a0000000000
	.p2align	3, 0x0
__real@41086a0000000000:
	.quad	0x41086a0000000000
	.section	.text,"xr",one_only,_ZN1m5quick17hb376ea45e26fe90bE,unique,17
	.p2align	4
_ZN1m5quick17hb376ea45e26fe90bE:
.Lfunc_begin10:
.seh_proc _ZN1m5quick17hb376ea45e26fe90bE
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 232
	.seh_stackalloc 232
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	vmovapd	xmmword ptr [rbp + 80], xmm7
	.seh_savexmm xmm7, 208
	vmovaps	xmmword ptr [rbp + 64], xmm6
	.seh_savexmm xmm6, 192
	.seh_endprologue
	mov	qword ptr [rbp + 56], -2
	mov	rsi, r8
	mov	qword ptr [rbp - 96], rcx
	mov	qword ptr [rbp - 88], rdx
	mov	qword ptr [rbp + 24], 0
	mov	qword ptr [rbp + 32], 8
	mov	qword ptr [rbp + 40], 0
	xor	r15d, r15d
	lea	r12, [rbp + 16]
	lea	rdi, [rbp - 56]
	mov	r13d, 1000000000
	lea	rbx, [rbp - 80]
	vmovsd	xmm6, qword ptr [rip + __real@41086a0000000000]
	xor	r14d, r14d
	jmp	.LBB16_1
	.p2align	4
.LBB16_23:
	mov	rax, qword ptr [rbp + 32]
	vmovsd	qword ptr [rax + 8*r15], xmm7
	inc	r15
	mov	qword ptr [rbp + 40], r15
.LBB16_1:
	cmp	r14d, 200
	jae	.LBB16_2
.Ltmp62:
	call	_ZN3std4time7Instant3now17hd8ed9798d5259c61E
.Ltmp63:
	inc	r14d
	mov	qword ptr [rbp - 56], rax
	mov	dword ptr [rbp - 48], edx
	xor	r15d, r15d
	cmp	r15d, 20
	jae	.LBB16_20
	.p2align	4
.LBB16_24:
	mov	dword ptr [rbp + 16], 10000
	#APP
	#NO_APP
	mov	ecx, dword ptr [rbp + 16]
.Ltmp68:
	call	rsi
.Ltmp69:
	inc	r15d
	mov	qword ptr [rbp + 16], rax
	#APP
	#NO_APP
	cmp	r15d, 20
	jb	.LBB16_24
.LBB16_20:
.Ltmp64:
	mov	rcx, rdi
	call	_ZN3std4time7Instant7elapsed17h8cf80520b2f9824dE
.Ltmp65:
	mov	ecx, edx
	mov	rdx, rax
	mulx	rdx, rax, r13
	mov	ecx, ecx
	add	rcx, rax
	adc	rdx, 0
	mov	qword ptr [rbp - 80], rcx
	mov	qword ptr [rbp - 72], rdx
	mov	rcx, rbx
	call	__floattidf
	vdivsd	xmm7, xmm0, xmm6
	mov	r15, qword ptr [rbp + 40]
	cmp	r15, qword ptr [rbp + 24]
	jne	.LBB16_23
.Ltmp66:
	lea	rcx, [rbp + 24]
	call	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h33da82c31c5d0cc2E
.Ltmp67:
	jmp	.LBB16_23
.LBB16_2:
	test	r15, r15
	je	.LBB16_13
	mov	rcx, qword ptr [rbp + 32]
	vmovsd	xmm0, qword ptr [rcx]
	vmovsd	qword ptr [rbp + 8], xmm0
	cmp	r15, 199
	jbe	.LBB16_15
	vmovsd	xmm0, qword ptr [rcx + 1592]
	vmovsd	qword ptr [rbp + 16], xmm0
	lea	rax, [rbp + 55]
	mov	qword ptr [rbp - 56], rax
.Ltmp54:
	lea	r8, [rbp - 56]
	mov	rdx, r15
	call	_ZN4core5slice4sort6stable14driftsort_main17h58807b6191e011f4E
.Ltmp55:
	mov	rdx, qword ptr [rbp + 40]
	cmp	rdx, 101
	jb	.LBB16_16
	mov	eax, 800
	add	rax, qword ptr [rbp + 32]
	lea	rcx, [rbp - 96]
	mov	qword ptr [rbp - 56], rcx
	lea	rcx, [rip + _ZN44_$LT$$RF$T$u20$as$u20$core..fmt..Display$GT$3fmt17h87222bef85bdbcb9E]
	mov	qword ptr [rbp - 48], rcx
	mov	qword ptr [rbp - 40], rax
	lea	rax, [rip + _ZN4core3fmt5float52_$LT$impl$u20$core..fmt..Display$u20$for$u20$f64$GT$3fmt17h7200379e6bd269f8E]
	mov	qword ptr [rbp - 32], rax
	lea	rcx, [rbp + 8]
	mov	qword ptr [rbp - 24], rcx
	mov	qword ptr [rbp - 16], rax
	mov	qword ptr [rbp - 8], r12
	mov	qword ptr [rbp], rax
.Ltmp58:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.51]
	lea	rdx, [rbp - 56]
	call	_ZN3std2io5stdio6_print17he5c02755361008baE
.Ltmp59:
	mov	rdx, qword ptr [rbp + 24]
	test	rdx, rdx
	je	.LBB16_9
	mov	rcx, qword ptr [rbp + 32]
	shl	rdx, 3
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB16_9:
	vmovaps	xmm6, xmmword ptr [rbp + 64]
	vmovaps	xmm7, xmmword ptr [rbp + 80]
	.seh_startepilogue
	add	rsp, 232
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB16_13:
.Ltmp60:
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.48]
	xor	ecx, ecx
	xor	edx, edx
	call	_ZN4core9panicking18panic_bounds_check17h0820c76ee752d65cE
.Ltmp61:
	jmp	.LBB16_14
.LBB16_15:
.Ltmp52:
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.49]
	mov	ecx, 199
	mov	rdx, r15
	call	_ZN4core9panicking18panic_bounds_check17h0820c76ee752d65cE
.Ltmp53:
	jmp	.LBB16_14
.LBB16_16:
.Ltmp56:
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.50]
	mov	ecx, 100
	call	_ZN4core9panicking18panic_bounds_check17h0820c76ee752d65cE
.Ltmp57:
.LBB16_14:
	ud2
	.seh_handlerdata
	.long	$cppxdata$_ZN1m5quick17hb376ea45e26fe90bE@IMGREL
	.section	.text,"xr",one_only,_ZN1m5quick17hb376ea45e26fe90bE,unique,17
	.seh_endproc
	.def	"?dtor$10@?0?_ZN1m5quick17hb376ea45e26fe90bE@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$10@?0?_ZN1m5quick17hb376ea45e26fe90bE@4HA":
.seh_proc "?dtor$10@?0?_ZN1m5quick17hb376ea45e26fe90bE@4HA"
.LBB16_10:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 72
	.seh_stackalloc 72
	lea	rbp, [rdx + 128]
	vmovapd	xmmword ptr [rsp + 32], xmm7
	.seh_savexmm xmm7, 32
	vmovapd	xmmword ptr [rsp + 48], xmm6
	.seh_savexmm xmm6, 48
	.seh_endprologue
	mov	rdx, qword ptr [rbp + 24]
	test	rdx, rdx
	je	.LBB16_12
	mov	rcx, qword ptr [rbp + 32]
	shl	rdx, 3
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB16_12:
	vmovaps	xmm6, xmmword ptr [rsp + 48]
	vmovaps	xmm7, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 72
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end10:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m5quick17hb376ea45e26fe90bE,unique,17
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN1m5quick17hb376ea45e26fe90bE,unique,10
	.p2align	2, 0x0
$cppxdata$_ZN1m5quick17hb376ea45e26fe90bE:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN1m5quick17hb376ea45e26fe90bE@IMGREL
	.long	0
	.long	0
	.long	5
	.long	$ip2state$_ZN1m5quick17hb376ea45e26fe90bE@IMGREL
	.long	184
	.long	0
	.long	1
$stateUnwindMap$_ZN1m5quick17hb376ea45e26fe90bE:
	.long	-1
	.long	"?dtor$10@?0?_ZN1m5quick17hb376ea45e26fe90bE@4HA"@IMGREL
$ip2state$_ZN1m5quick17hb376ea45e26fe90bE:
	.long	.Lfunc_begin10@IMGREL
	.long	-1
	.long	.Ltmp62@IMGREL+1
	.long	0
	.long	.Ltmp65@IMGREL+1
	.long	-1
	.long	.Ltmp66@IMGREL+1
	.long	0
	.long	.Ltmp57@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN1m5quick17hb376ea45e26fe90bE,unique,17

	.def	_ZN1m9rjc_deque17haeb9b4f0bb613c19E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN1m9rjc_deque17haeb9b4f0bb613c19E,unique,18
	.p2align	4
_ZN1m9rjc_deque17haeb9b4f0bb613c19E:
.Lfunc_begin11:
.seh_proc _ZN1m9rjc_deque17haeb9b4f0bb613c19E
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 72
	.seh_stackalloc 72
	lea	rbp, [rsp + 64]
	.seh_setframe rbp, 64
	.seh_endprologue
	mov	qword ptr [rbp], -2
	mov	rsi, rcx
	mov	qword ptr [rbp - 32], 0
	mov	qword ptr [rbp - 24], 4
	vxorps	xmm0, xmm0, xmm0
	vmovups	xmmword ptr [rbp - 16], xmm0
	test	edx, edx
	jle	.LBB17_14
	mov	edi, edx
	mov	r14d, 1
	xor	eax, eax
	lea	rbx, [rbp - 32]
	xor	r15d, r15d
	jmp	.LBB17_2
	.p2align	4
.LBB17_7:
	dec	edi
	je	.LBB17_8
.LBB17_2:
	mov	rcx, qword ptr [rbp - 32]
	cmp	rax, rcx
	jne	.LBB17_5
.Ltmp70:
	mov	rcx, rbx
	call	_ZN5alloc11collections9vec_deque21VecDeque$LT$T$C$A$GT$4grow17h2ba8f144f70e7c20E.llvm.3800147336620868194
.Ltmp71:
	mov	rcx, qword ptr [rbp - 32]
	mov	rax, qword ptr [rbp - 8]
.LBB17_5:
	imul	r14d, r14d, 1103515245
	add	r14d, 12345
	mov	edx, r14d
	shr	edx, 8
	lea	r8, [rax + 1]
	mov	qword ptr [rbp - 8], r8
	add	rax, qword ptr [rbp - 16]
	cmp	rax, rcx
	mov	r8d, 0
	cmovae	r8, rcx
	sub	rax, r8
	mov	rcx, qword ptr [rbp - 24]
	mov	dword ptr [rcx + 4*rax], edx
	mov	rax, qword ptr [rbp - 8]
	cmp	rax, 1000
	jle	.LBB17_7
	mov	rcx, r15
	shl	rcx, 5
	sub	rcx, r15
	mov	rdx, qword ptr [rbp - 16]
	lea	r8, [rdx + 1]
	mov	r9, qword ptr [rbp - 32]
	cmp	r8, r9
	mov	r8d, 0
	cmovae	r8, r9
	mov	r9, qword ptr [rbp - 24]
	neg	r8
	add	r8, rdx
	inc	r8
	mov	qword ptr [rbp - 16], r8
	dec	rax
	mov	qword ptr [rbp - 8], rax
	movsxd	r15, dword ptr [r9 + 4*rdx]
	add	r15, rcx
	jmp	.LBB17_7
.LBB17_8:
	mov	rdx, qword ptr [rbp - 32]
	add	rax, r15
	mov	qword ptr [rsi + 8], rax
	mov	dword ptr [rsi], 6
	test	rdx, rdx
	je	.LBB17_10
	mov	rcx, qword ptr [rbp - 24]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	jmp	.LBB17_10
.LBB17_14:
	mov	qword ptr [rsi + 8], 0
	mov	dword ptr [rsi], 6
.LBB17_10:
	.seh_startepilogue
	add	rsp, 72
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN1m9rjc_deque17haeb9b4f0bb613c19E@IMGREL
	.section	.text,"xr",one_only,_ZN1m9rjc_deque17haeb9b4f0bb613c19E,unique,18
	.seh_endproc
	.def	"?dtor$11@?0?_ZN1m9rjc_deque17haeb9b4f0bb613c19E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$11@?0?_ZN1m9rjc_deque17haeb9b4f0bb613c19E@4HA":
.seh_proc "?dtor$11@?0?_ZN1m9rjc_deque17haeb9b4f0bb613c19E@4HA"
.LBB17_11:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 64]
	.seh_endprologue
	mov	rdx, qword ptr [rbp - 32]
	test	rdx, rdx
	je	.LBB17_13
	mov	rcx, qword ptr [rbp - 24]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB17_13:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end11:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN1m9rjc_deque17haeb9b4f0bb613c19E,unique,18
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN1m9rjc_deque17haeb9b4f0bb613c19E,unique,11
	.p2align	2, 0x0
$cppxdata$_ZN1m9rjc_deque17haeb9b4f0bb613c19E:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN1m9rjc_deque17haeb9b4f0bb613c19E@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN1m9rjc_deque17haeb9b4f0bb613c19E@IMGREL
	.long	64
	.long	0
	.long	1
$stateUnwindMap$_ZN1m9rjc_deque17haeb9b4f0bb613c19E:
	.long	-1
	.long	"?dtor$11@?0?_ZN1m9rjc_deque17haeb9b4f0bb613c19E@4HA"@IMGREL
$ip2state$_ZN1m9rjc_deque17haeb9b4f0bb613c19E:
	.long	.Lfunc_begin11@IMGREL
	.long	-1
	.long	.Ltmp70@IMGREL+1
	.long	0
	.long	.Ltmp71@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN1m9rjc_deque17haeb9b4f0bb613c19E,unique,18

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h06bb4a595f5b83beE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h06bb4a595f5b83beE,unique,19
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h06bb4a595f5b83beE:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h06bb4a595f5b83beE
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB18_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.20]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB18_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h24fddaca22c64c74E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h24fddaca22c64c74E,unique,20
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h24fddaca22c64c74E:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h24fddaca22c64c74E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB19_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.16]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB19_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h3f0258fd44070432E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h3f0258fd44070432E,unique,21
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h3f0258fd44070432E:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h3f0258fd44070432E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB20_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.23]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB20_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h7edb752986f9e78bE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h7edb752986f9e78bE,unique,22
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h7edb752986f9e78bE:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h7edb752986f9e78bE
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB21_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.22]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB21_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17ha3b5b219f3b98170E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17ha3b5b219f3b98170E,unique,23
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17ha3b5b219f3b98170E:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17ha3b5b219f3b98170E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB22_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.21]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB22_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hcab6ac6b29174ab7E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hcab6ac6b29174ab7E,unique,24
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hcab6ac6b29174ab7E:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hcab6ac6b29174ab7E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB23_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.19]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB23_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hccd7654265bec850E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hccd7654265bec850E,unique,25
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hccd7654265bec850E:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hccd7654265bec850E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB24_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.18]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB24_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17he3a99501aa8e5c3bE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17he3a99501aa8e5c3bE,unique,26
	.p2align	4
_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17he3a99501aa8e5c3bE:
.seh_proc _ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17he3a99501aa8e5c3bE
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	movzx	ecx, byte ptr [rax]
	mov	byte ptr [rax], 0
	cmp	cl, 1
	jne	.LBB25_2
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.17]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB25_2:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h02b251df8a36fd56E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h02b251df8a36fd56E,unique,27
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h02b251df8a36fd56E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h02b251df8a36fd56E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB26_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.22]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB26_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h27bc7e95c21ee8b0E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h27bc7e95c21ee8b0E,unique,28
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h27bc7e95c21ee8b0E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h27bc7e95c21ee8b0E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB27_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.19]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB27_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE,unique,29
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE:
	ret

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h519a6d4ff908b6d7E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h519a6d4ff908b6d7E,unique,30
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h519a6d4ff908b6d7E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h519a6d4ff908b6d7E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB29_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.16]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB29_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h51b47dceddc2ab06E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h51b47dceddc2ab06E,unique,31
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h51b47dceddc2ab06E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h51b47dceddc2ab06E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB30_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.20]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB30_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h70edd32e577e56d0E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h70edd32e577e56d0E,unique,32
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h70edd32e577e56d0E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h70edd32e577e56d0E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB31_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.18]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB31_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hbe3b14bc94b9e617E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hbe3b14bc94b9e617E,unique,33
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hbe3b14bc94b9e617E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hbe3b14bc94b9e617E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB32_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.23]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB32_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hcb387a64b32abae3E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hcb387a64b32abae3E,unique,34
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hcb387a64b32abae3E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hcb387a64b32abae3E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB33_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.21]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB33_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hf4b84d9bfd0a06d0E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hf4b84d9bfd0a06d0E,unique,35
	.p2align	4
_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hf4b84d9bfd0a06d0E:
.seh_proc _ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hf4b84d9bfd0a06d0E
	sub	rsp, 40
	.seh_stackalloc 40
	.seh_endprologue
	mov	rax, qword ptr [rcx]
	cmp	byte ptr [rax], 0
	mov	byte ptr [rax], 0
	je	.LBB34_1
	lea	rdx, [rip + anon.f70445cad79adf6c0f912f891859e773.17]
	mov	ecx, 1
	.seh_startepilogue
	add	rsp, 40
	.seh_endepilogue
	jmp	_ZN3std9panicking8set_hook17h86527368ff666c53E
.LBB34_1:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.62]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
	int3
	.seh_endproc

	.def	_ZN4core3ptr105drop_in_place$LT$core..result..Result$LT$alloc..ffi..c_str..CString$C$alloc..ffi..c_str..NulError$GT$$GT$17h9e8a8a4a501b4a9dE;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ptr105drop_in_place$LT$core..result..Result$LT$alloc..ffi..c_str..CString$C$alloc..ffi..c_str..NulError$GT$$GT$17h9e8a8a4a501b4a9dE,unique,36
	.p2align	4
_ZN4core3ptr105drop_in_place$LT$core..result..Result$LT$alloc..ffi..c_str..CString$C$alloc..ffi..c_str..NulError$GT$$GT$17h9e8a8a4a501b4a9dE:
	mov	rdx, qword ptr [rcx]
	mov	rax, rdx
	neg	rax
	jno	.LBB35_3
	mov	rax, qword ptr [rcx + 8]
	mov	rdx, qword ptr [rcx + 16]
	mov	byte ptr [rax], 0
	test	rdx, rdx
	je	.LBB35_4
	mov	r8d, 1
	mov	rcx, rax
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB35_3:
	jae	.LBB35_4
	mov	rcx, qword ptr [rcx + 8]
	mov	r8d, 1
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB35_4:
	ret

	.def	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E;
	.scl	3;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E,unique,37
	.p2align	4
_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E:
.Lfunc_begin12:
.seh_proc _ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	sub	rsp, 64
	.seh_stackalloc 64
	lea	rbp, [rsp + 64]
	.seh_setframe rbp, 64
	.seh_endprologue
	mov	qword ptr [rbp - 8], -2
	mov	qword ptr [rbp - 24], rcx
	mov	qword ptr [rbp - 16], rdx
	mov	rax, qword ptr [rdx]
	test	rax, rax
	je	.LBB36_2
.Ltmp72:
	mov	rcx, qword ptr [rbp - 24]
	call	rax
.Ltmp73:
.LBB36_2:
	mov	rcx, qword ptr [rbp - 24]
	mov	rax, qword ptr [rbp - 16]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB36_3
	mov	r8, qword ptr [rax + 16]
	.seh_startepilogue
	add	rsp, 64
	pop	rbp
	.seh_endepilogue
	jmp	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB36_3:
	nop
	.seh_startepilogue
	add	rsp, 64
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@IMGREL
	.section	.text,"xr",one_only,_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E,unique,37
	.seh_endproc
	.def	"?dtor$4@?0?_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$4@?0?_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@4HA":
.seh_proc "?dtor$4@?0?_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@4HA"
.LBB36_4:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	sub	rsp, 32
	.seh_stackalloc 32
	lea	rbp, [rdx + 64]
	.seh_endprologue
	mov	rcx, qword ptr [rbp - 24]
	mov	rax, qword ptr [rbp - 16]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB36_6
	mov	rax, qword ptr [rbp - 16]
	mov	r8, qword ptr [rax + 16]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB36_6:
	nop
	.seh_startepilogue
	add	rsp, 32
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end12:
	.seh_handlerdata
	.section	.text,"xr",one_only,_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E,unique,37
	.seh_endproc
	.section	.xdata,"dr",associative,_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E,unique,12
	.p2align	2, 0x0
$cppxdata$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E:
	.long	429065506
	.long	1
	.long	$stateUnwindMap$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@IMGREL
	.long	0
	.long	0
	.long	3
	.long	$ip2state$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@IMGREL
	.long	56
	.long	0
	.long	1
$stateUnwindMap$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E:
	.long	-1
	.long	"?dtor$4@?0?_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E@4HA"@IMGREL
$ip2state$_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E:
	.long	.Lfunc_begin12@IMGREL
	.long	-1
	.long	.Ltmp72@IMGREL+1
	.long	0
	.long	.Ltmp73@IMGREL+1
	.long	-1
	.section	.text,"xr",one_only,_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E,unique,37

	.def	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE,unique,38
	.globl	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	.p2align	4
_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE:
	mov	rax, rdx
	mov	rdx, qword ptr [rcx + 8]
	cmp	dword ptr [rcx], 1
	jne	.LBB37_2
	mov	eax, dword ptr [rax]
	xor	rdx, rax
	movabs	rax, -7046029254386353131
	mulx	rax, rcx, rax
	xor	rax, rcx
	ret
.LBB37_2:
	mov	r8, qword ptr [rcx + 16]
	movabs	r9, 8317987319222330741
	xor	r9, rdx
	movabs	r10, 7237128888997146477
	xor	r10, r8
	movabs	rcx, 7816392313619706465
	xor	rcx, rdx
	mov	edx, dword ptr [rax]
	movabs	rax, 288230376151711744
	or	rax, rdx
	movabs	rdx, 8387220255154660723
	xor	rdx, r8
	xor	rdx, rax
	add	r9, r10
	add	rcx, rdx
	rorx	r8, r10, 51
	xor	r8, r9
	rorx	rdx, rdx, 48
	xor	rdx, rcx
	rorx	r9, r9, 32
	add	rcx, r8
	add	r9, rdx
	rorx	r8, r8, 47
	xor	r8, rcx
	rorx	rdx, rdx, 43
	xor	rdx, r9
	rorx	rcx, rcx, 32
	xor	r9, rax
	xor	rcx, 255
	add	r9, r8
	add	rcx, rdx
	rorx	rax, r8, 51
	xor	rax, r9
	rorx	rdx, rdx, 48
	xor	rdx, rcx
	rorx	r8, r9, 32
	add	rcx, rax
	add	r8, rdx
	rorx	rax, rax, 47
	xor	rax, rcx
	rorx	rdx, rdx, 43
	xor	rdx, r8
	rorx	rcx, rcx, 32
	add	r8, rax
	add	rcx, rdx
	rorx	rax, rax, 51
	xor	rax, r8
	rorx	rdx, rdx, 48
	xor	rdx, rcx
	rorx	r8, r8, 32
	add	rcx, rax
	add	r8, rdx
	rorx	rax, rax, 47
	xor	rax, rcx
	rorx	rdx, rdx, 43
	xor	rdx, r8
	rorx	rcx, rcx, 32
	add	r8, rax
	add	rcx, rdx
	rorx	rax, rax, 51
	xor	rax, r8
	rorx	rdx, rdx, 48
	xor	rdx, rcx
	add	rcx, rax
	rorx	rax, rax, 47
	rorx	rdx, rdx, 43
	xor	rdx, rax
	rorx	rax, rcx, 32
	xor	rax, rdx
	xor	rax, rcx
	ret

	.def	__rjc_deque_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.globl	__rjc_deque_checked_scalar
	.p2align	4
__rjc_deque_checked_scalar:
.Lfunc_begin13:
.seh_proc __rjc_deque_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 136
	.seh_stackalloc 136
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp - 8], -2
	mov	qword ptr [rbp - 72], rcx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB38_5
.LBB38_1:
.Ltmp76:
	lea	rcx, [rbp - 40]
	call	_ZN1m9rjc_deque17haeb9b4f0bb613c19E
.Ltmp77:
	mov	rdi, qword ptr [rbp - 40]
	mov	rsi, qword ptr [rbp - 32]
	cmp	edi, 6
	jne	.LBB38_21
.LBB38_3:
	xor	edx, edx
.LBB38_4:
	mov	rax, qword ptr [rbp - 72]
	mov	qword ptr [rax], rsi
	mov	qword ptr [rax + 8], rdx
	.seh_startepilogue
	add	rsp, 136
	pop	rbx
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
.LBB38_5:
	mov	rsi, rdx
	mov	byte ptr [rbp - 64], 1
	lea	rax, [rbp - 64]
	mov	qword ptr [rbp - 40], rax
.Ltmp74:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.57]
	lea	r8, [rbp - 40]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp75:
	mov	rdx, rsi
	jmp	.LBB38_1
.LBB38_12:
$ehgcr_38_12:
.Ltmp82:
	lea	rcx, [rbp - 64]
	mov	rdx, qword ptr [rbp - 24]
	mov	rax, qword ptr [rbp - 16]
	call	qword ptr [rax + 24]
.Ltmp83:
	vmovdqa	xmm0, xmmword ptr [rbp - 64]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB38_15
	mov	rcx, qword ptr [rbp - 24]
	mov	ebx, dword ptr [rcx]
	mov	edi, dword ptr [rcx + 4]
	mov	rsi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rdi, 32
	jmp	.LBB38_20
.LBB38_15:
	mov	rax, qword ptr [rbp - 16]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB38_17
.Ltmp84:
	mov	rcx, qword ptr [rbp - 24]
	call	rax
.Ltmp85:
.LBB38_17:
	mov	rax, qword ptr [rbp - 16]
	mov	rdx, qword ptr [rax + 8]
	mov	ebx, 5
	test	rdx, rdx
	je	.LBB38_19
	mov	rax, qword ptr [rbp - 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 24]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB38_19:
	xor	edi, edi
.LBB38_20:
	or	rdi, rbx
	cmp	edi, 6
	je	.LBB38_3
.LBB38_21:
	mov	qword ptr [rbp - 88], rdi
	mov	qword ptr [rbp - 80], rsi
	mov	ecx, edi
	lea	rax, [rip + .LJTI38_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB38_22:
	mov	edx, 1
	mov	rsi, rcx
	jmp	.LBB38_4
.LBB38_23:
	mov	edx, 6
	jmp	.LBB38_4
.LBB38_24:
	sar	rdi, 32
	mov	edx, 3
	mov	rsi, rdi
	jmp	.LBB38_4
.LBB38_25:
	mov	edx, 4
	jmp	.LBB38_4
.LBB38_26:
	mov	edx, 2
	mov	rsi, qword ptr [rbp - 84]
	jmp	.LBB38_4
.LBB38_27:
	mov	edx, 5
	xor	esi, esi
	jmp	.LBB38_4
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?catch$7@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$7@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?catch$7@?0?__rjc_deque_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB38_7:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp]
.Ltmp80:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 24], rax
	mov	qword ptr [rbp - 16], rdx
.Ltmp81:
	lea	rax, [rip + .LBB38_12]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?catch$9@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$9@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?catch$9@?0?__rjc_deque_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB38_9:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?catch$10@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$10@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?catch$10@?0?__rjc_deque_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB38_10:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
.Ltmp78:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 24], rax
	mov	qword ptr [rbp - 16], rdx
.Ltmp79:
	lea	rax, [rip + .LBB38_12]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?dtor$28@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$28@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?dtor$28@?0?__rjc_deque_checked_scalar@4HA"
.LBB38_28:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp - 16]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB38_30
	mov	rax, qword ptr [rbp - 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 24]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB38_30:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?catch$31@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$31@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?catch$31@?0?__rjc_deque_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB38_31:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?dtor$32@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$32@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?dtor$32@?0?__rjc_deque_checked_scalar@4HA"
.LBB38_32:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp - 24]
	mov	rdx, qword ptr [rbp - 16]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.def	"?catch$33@?0?__rjc_deque_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$33@?0?__rjc_deque_checked_scalar@4HA":
.seh_proc "?catch$33@?0?__rjc_deque_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB38_33:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end13:
	.section	.rdata,"dr",associative,__rjc_deque_checked_scalar,unique,40
	.p2align	2, 0x0
.LJTI38_0:
	.long	.LBB38_22-.LJTI38_0
	.long	.LBB38_26-.LJTI38_0
	.long	.LBB38_24-.LJTI38_0
	.long	.LBB38_25-.LJTI38_0
	.long	.LBB38_23-.LJTI38_0
	.long	.LBB38_27-.LJTI38_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_deque_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_deque_checked_scalar,unique,13
	.p2align	2, 0x0
$cppxdata$__rjc_deque_checked_scalar:
	.long	429065506
	.long	10
	.long	$stateUnwindMap$__rjc_deque_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_deque_checked_scalar@IMGREL
	.long	15
	.long	$ip2state$__rjc_deque_checked_scalar@IMGREL
	.long	120
	.long	0
	.long	1
$stateUnwindMap$__rjc_deque_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$28@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$32@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	0
	.long	0
	.long	4
	.long	0
	.long	4
	.long	0
	.long	4
	.long	0
	.long	4
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_deque_checked_scalar:
	.long	3
	.long	3
	.long	8
	.long	2
	.long	$handlerMap$0$__rjc_deque_checked_scalar@IMGREL
	.long	5
	.long	5
	.long	6
	.long	1
	.long	$handlerMap$1$__rjc_deque_checked_scalar@IMGREL
	.long	7
	.long	7
	.long	8
	.long	1
	.long	$handlerMap$2$__rjc_deque_checked_scalar@IMGREL
	.long	0
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$3$__rjc_deque_checked_scalar@IMGREL
$handlerMap$0$__rjc_deque_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	128
	.long	"?catch$7@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	88
	.long	64
	.long	0
	.long	0
	.long	"?catch$10@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	88
$handlerMap$1$__rjc_deque_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$9@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	88
$handlerMap$2$__rjc_deque_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$31@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	88
$handlerMap$3$__rjc_deque_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$33@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	88
$ip2state$__rjc_deque_checked_scalar:
	.long	.Lfunc_begin13@IMGREL
	.long	-1
	.long	.Ltmp76@IMGREL+1
	.long	3
	.long	.Ltmp74@IMGREL+1
	.long	0
	.long	.Ltmp82@IMGREL+1
	.long	2
	.long	.Ltmp84@IMGREL+1
	.long	1
	.long	.Ltmp85@IMGREL+1
	.long	-1
	.long	"?catch$7@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	4
	.long	.Ltmp80@IMGREL+1
	.long	5
	.long	.Ltmp81@IMGREL+1
	.long	4
	.long	"?catch$9@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	6
	.long	"?catch$10@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	4
	.long	.Ltmp78@IMGREL+1
	.long	7
	.long	.Ltmp79@IMGREL+1
	.long	4
	.long	"?catch$31@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	8
	.long	"?catch$33@?0?__rjc_deque_checked_scalar@4HA"@IMGREL
	.long	9
	.section	.text,"xr",one_only,__rjc_deque_checked_scalar,unique,39

	.def	__rjc_fastMap_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.globl	__rjc_fastMap_checked_scalar
	.p2align	4
__rjc_fastMap_checked_scalar:
.Lfunc_begin14:
.seh_proc __rjc_fastMap_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 216
	.seh_stackalloc 216
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	vmovdqa	xmmword ptr [rbp + 64], xmm6
	.seh_savexmm xmm6, 192
	.seh_endprologue
	mov	qword ptr [rbp + 48], -2
	mov	rsi, rdx
	mov	qword ptr [rbp - 64], rcx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB39_51
.LBB39_1:
.Ltmp88:
	call	_ZN3std4hash6random11RandomState3new4KEYS29_$u7b$$u7b$constant$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$51__RUST_STD_INTERNAL_VAL$u7b$$u7b$tls.shim$u7d$$u7d$17h7dd6df5c46980345E
.Ltmp89:
	mov	rdi, rax
	cmp	byte ptr [rax + 16], 1
	jne	.LBB39_52
	mov	rax, qword ptr [rdi]
	mov	rdx, qword ptr [rdi + 8]
.LBB39_4:
	lea	rcx, [rax + 1]
	mov	qword ptr [rdi], rcx
	mov	qword ptr [rbp - 32], 0
	mov	qword ptr [rbp - 24], rax
	mov	qword ptr [rbp - 16], rdx
	vmovdqu	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.26]
	vmovdqu	ymmword ptr [rbp - 8], ymm0
.Ltmp92:
	vzeroupper
	call	_ZN3std4hash6random11RandomState3new4KEYS29_$u7b$$u7b$constant$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$51__RUST_STD_INTERNAL_VAL$u7b$$u7b$tls.shim$u7d$$u7d$17h7dd6df5c46980345E
.Ltmp93:
	mov	rdi, rax
	cmp	byte ptr [rax + 16], 1
	jne	.LBB39_54
	mov	rax, qword ptr [rdi]
	mov	rdx, qword ptr [rdi + 8]
.LBB39_7:
	lea	rcx, [rax + 1]
	mov	qword ptr [rdi], rcx
	movabs	rcx, 8317987319222330741
	xor	rcx, rax
	movabs	r8, 7237128888997146477
	xor	r8, rdx
	movabs	r9, 7816392313619706465
	xor	r9, rax
	movabs	rax, 8459277849192588659
	xor	rax, rdx
	add	rcx, r8
	add	r9, rax
	rorx	rdx, r8, 51
	xor	rdx, rcx
	rorx	rax, rax, 48
	xor	rax, r9
	rorx	rcx, rcx, 32
	add	r9, rdx
	add	rcx, rax
	rorx	rdx, rdx, 47
	xor	rdx, r9
	rorx	rax, rax, 43
	xor	rax, rcx
	rorx	r8, r9, 32
	movabs	r9, 72057594037927936
	xor	r9, rcx
	xor	r8, 255
	add	r9, rdx
	add	r8, rax
	rorx	rcx, rdx, 51
	xor	rcx, r9
	rorx	rax, rax, 48
	xor	rax, r8
	rorx	rdx, r9, 32
	add	r8, rcx
	add	rdx, rax
	rorx	rcx, rcx, 47
	xor	rcx, r8
	rorx	rax, rax, 43
	xor	rax, rdx
	rorx	r8, r8, 32
	add	rdx, rcx
	add	r8, rax
	rorx	rcx, rcx, 51
	xor	rcx, rdx
	rorx	rax, rax, 48
	xor	rax, r8
	rorx	rdx, rdx, 32
	add	r8, rcx
	add	rdx, rax
	rorx	rcx, rcx, 47
	xor	rcx, r8
	rorx	rax, rax, 43
	xor	rax, rdx
	rorx	r8, r8, 32
	add	rdx, rcx
	add	r8, rax
	rorx	rcx, rcx, 51
	xor	rcx, rdx
	rorx	rax, rax, 48
	xor	rax, r8
	add	r8, rcx
	rorx	rcx, rcx, 47
	rorx	rax, rax, 43
	xor	rax, rcx
	rorx	rdi, r8, 32
	xor	rdi, r8
	xor	rdi, rax
	mov	rdx, qword ptr [rbp]
	test	rdx, rdx
	je	.LBB39_10
	mov	rax, rdx
	shl	rax, 4
	add	rdx, rax
	add	rdx, 33
	je	.LBB39_10
	mov	rcx, qword ptr [rbp - 8]
	sub	rcx, rax
	add	rcx, -16
	mov	r8d, 16
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB39_10:
	mov	qword ptr [rbp - 32], 1
	mov	qword ptr [rbp - 24], rdi
	lea	rax, [rbp - 8]
	vmovdqu	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.26]
	vmovdqu	ymmword ptr [rax], ymm0
	mov	r12d, 1
	vpcmpeqd	xmm6, xmm6, xmm6
	xor	r13d, r13d
	cmp	r13d, esi
	jge	.LBB39_26
	.p2align	4
.LBB39_11:
	imul	r12d, r12d, 1103515245
	add	r12d, 12345
	mov	r15d, r12d
	shr	r15d, 8
	mov	dword ptr [rbp + 28], r15d
	mov	r14, qword ptr [rbp + 16]
	test	r14, r14
	je	.LBB39_18
	lea	rcx, [rbp - 32]
	lea	rdx, [rbp + 28]
	vzeroupper
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	r8, rax
	shr	r8, 57
	mov	rcx, qword ptr [rbp - 8]
	mov	rdx, qword ptr [rbp]
	vmovd	xmm0, r8d
	vpbroadcastb	xmm0, xmm0
	lea	rdi, [rcx - 16]
	xor	r9d, r9d
.LBB39_13:
	and	rax, rdx
	vmovdqu	xmm1, xmmword ptr [rcx + rax]
	vpcmpeqb	xmm2, xmm1, xmm0
	vpmovmskb	r10d, xmm2
	test	r10d, r10d
	je	.LBB39_16
.LBB39_14:
	xor	r11d, r11d
	tzcnt	r11d, r10d
	add	r11, rax
	and	r11, rdx
	shl	r11, 4
	mov	r8, rdi
	sub	r8, r11
	cmp	r15d, dword ptr [r8]
	je	.LBB39_19
	lea	r8d, [r10 - 1]
	and	r8w, r10w
	mov	r10d, r8d
	jne	.LBB39_14
	.p2align	4
.LBB39_16:
	vpcmpeqb	xmm1, xmm1, xmm6
	vpmovmskb	r8d, xmm1
	test	r8d, r8d
	jne	.LBB39_18
	add	rax, r9
	add	rax, 16
	add	r9, 16
	jmp	.LBB39_13
	.p2align	4
.LBB39_18:
	cmp	qword ptr [rbp + 8], 0
	je	.LBB39_21
.LBB39_19:
.Ltmp98:
	mov	r8d, r13d
	lea	rcx, [rbp - 32]
	mov	edx, r15d
	vzeroupper
	call	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE
.Ltmp99:
	mov	rbx, rax
	inc	r13d
	cmp	r13d, esi
	jl	.LBB39_11
	jmp	.LBB39_26
.LBB39_21:
.Ltmp96:
	mov	edx, 1
	lea	rcx, [rbp - 8]
	lea	r8, [rbp - 32]
	xor	r9d, r9d
	vzeroupper
	call	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE
.Ltmp97:
	movabs	rcx, -9223372036854775807
	cmp	rax, rcx
	je	.LBB39_19
	cmp	r14, -1
	je	.LBB39_56
	mov	rdi, r14
	shl	rdi, 4
	add	rdi, 16
	mov	rax, rdi
	shr	rax, 63
	movabs	rcx, 1152921504606846975
	cmp	r14, rcx
	lea	rax, [rax + rax + 3]
	mov	esi, 5
	cmovb	rsi, rax
.LBB39_25:
	movabs	rax, -4294967296
	and	rbx, rax
	jmp	.LBB39_45
.LBB39_26:
	mov	rcx, qword ptr [rbp + 16]
	test	esi, esi
	mov	qword ptr [rbp - 56], rcx
	jle	.LBB39_37
	test	rcx, rcx
	je	.LBB39_38
	mov	rax, qword ptr [rbp - 8]
	mov	r12, qword ptr [rbp]
	lea	rcx, [rax - 16]
	mov	qword ptr [rbp + 40], rcx
	mov	rdi, rax
	add	rax, -8
	mov	qword ptr [rbp + 32], rax
	mov	ebx, 1
	xor	r14d, r14d
	vpcmpeqd	xmm6, xmm6, xmm6
	xor	ecx, ecx
	jmp	.LBB39_36
	.p2align	4
.LBB39_29:
	and	rax, r12
	vmovdqu	xmm1, xmmword ptr [rdi + rax]
	vpcmpeqb	xmm2, xmm1, xmm0
	vpmovmskb	ecx, xmm2
	test	ecx, ecx
	je	.LBB39_32
.LBB39_30:
	xor	r8d, r8d
	tzcnt	r8d, ecx
	add	r8, rax
	and	r8, r12
	mov	r9, r8
	shl	r9, 4
	mov	r10, qword ptr [rbp + 40]
	sub	r10, r9
	cmp	r15d, dword ptr [r10]
	je	.LBB39_34
	lea	r8d, [rcx - 1]
	and	r8w, cx
	mov	ecx, r8d
	jne	.LBB39_30
	.p2align	4
.LBB39_32:
	vpcmpeqb	xmm1, xmm1, xmm6
	vpmovmskb	r8d, xmm1
	mov	rcx, -1
	test	r8d, r8d
	jne	.LBB39_35
	add	rax, rdx
	add	rax, 16
	add	rdx, 16
	jmp	.LBB39_29
	.p2align	4
.LBB39_34:
	neg	r8
	shl	r8, 4
	mov	rax, qword ptr [rbp + 32]
	mov	rcx, qword ptr [rax + r8]
.LBB39_35:
	add	rcx, r13
	inc	r14d
	cmp	r14d, esi
	je	.LBB39_44
.LBB39_36:
	imul	ebx, ebx, 1103515245
	add	ebx, 12345
	mov	eax, ebx
	shr	eax, 8
	mov	r15d, r14d
	and	r15d, 1
	neg	r15d
	xor	r15d, eax
	mov	r13, rcx
	shl	r13, 5
	sub	r13, rcx
	lea	rcx, [rbp - 32]
	mov	qword ptr [rbp - 48], rcx
	mov	dword ptr [rbp - 40], r15d
	lea	rdx, [rbp - 40]
	vzeroupper
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	rcx, rax
	shr	rcx, 57
	vmovd	xmm0, ecx
	vpbroadcastb	xmm0, xmm0
	xor	edx, edx
	jmp	.LBB39_29
.LBB39_37:
	xor	ecx, ecx
	jmp	.LBB39_44
.LBB39_38:
	mov	eax, esi
	and	eax, 7
	cmp	esi, 8
	jae	.LBB39_40
	xor	ecx, ecx
	jmp	.LBB39_42
.LBB39_40:
	and	esi, 2147483640
	xor	ecx, ecx
	movabs	rdx, 852891037441
	movabs	r8, -28429701248
	.p2align	4
.LBB39_41:
	imul	rcx, rdx
	add	rcx, r8
	add	esi, -8
	jne	.LBB39_41
.LBB39_42:
	test	eax, eax
	je	.LBB39_44
	.p2align	4
.LBB39_43:
	mov	rdx, rcx
	shl	rdx, 5
	not	rcx
	add	rcx, rdx
	dec	eax
	jne	.LBB39_43
.LBB39_44:
	mov	rdi, qword ptr [rbp - 56]
	add	rdi, rcx
	mov	esi, 6
	xor	ebx, ebx
.LBB39_45:
	mov	rdx, qword ptr [rbp]
	test	rdx, rdx
	je	.LBB39_48
	mov	rax, rdx
	shl	rax, 4
	add	rdx, rax
	add	rdx, 33
	je	.LBB39_48
	mov	rcx, qword ptr [rbp - 8]
	sub	rcx, rax
	add	rcx, -16
	mov	r8d, 16
	vzeroupper
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB39_48:
	or	rsi, rbx
	cmp	esi, 6
	jne	.LBB39_72
.LBB39_49:
	xor	edx, edx
.LBB39_50:
	mov	rax, qword ptr [rbp - 64]
	mov	qword ptr [rax], rdi
	mov	qword ptr [rax + 8], rdx
	vmovaps	xmm6, xmmword ptr [rbp + 64]
	.seh_startepilogue
	add	rsp, 216
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	vzeroupper
	ret
.LBB39_51:
	mov	byte ptr [rbp - 48], 1
	lea	rax, [rbp - 48]
	mov	qword ptr [rbp - 32], rax
.Ltmp86:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.54]
	lea	r8, [rbp - 32]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp87:
	jmp	.LBB39_1
.LBB39_52:
.Ltmp90:
	call	_ZN3std3sys6random19hashmap_random_keys17h8b2446a0aa56b54dE
.Ltmp91:
	mov	qword ptr [rdi], rax
	mov	qword ptr [rdi + 8], rdx
	mov	byte ptr [rdi + 16], 1
	jmp	.LBB39_4
.LBB39_54:
.Ltmp94:
	call	_ZN3std3sys6random19hashmap_random_keys17h8b2446a0aa56b54dE
.Ltmp95:
	mov	qword ptr [rdi], rax
	mov	qword ptr [rdi + 8], rdx
	mov	byte ptr [rdi + 16], 1
	jmp	.LBB39_7
.LBB39_56:
	mov	esi, 5
	jmp	.LBB39_25
.LBB39_63:
$ehgcr_39_63:
.Ltmp104:
	lea	rcx, [rbp - 48]
	mov	rdx, qword ptr [rbp + 32]
	mov	rax, qword ptr [rbp + 40]
	call	qword ptr [rax + 24]
.Ltmp105:
	vmovdqa	xmm0, xmmword ptr [rbp - 48]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB39_66
	mov	rcx, qword ptr [rbp + 32]
	mov	edi, dword ptr [rcx]
	mov	esi, dword ptr [rcx + 4]
	mov	rbx, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rsi, 32
	jmp	.LBB39_71
.LBB39_66:
	mov	rax, qword ptr [rbp + 40]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB39_68
.Ltmp106:
	mov	rcx, qword ptr [rbp + 32]
	call	rax
.Ltmp107:
.LBB39_68:
	mov	rax, qword ptr [rbp + 40]
	mov	rdx, qword ptr [rax + 8]
	mov	edi, 5
	test	rdx, rdx
	je	.LBB39_70
	mov	rax, qword ptr [rbp + 40]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB39_70:
	xor	esi, esi
.LBB39_71:
	or	rsi, rdi
	mov	rdi, rbx
	cmp	esi, 6
	je	.LBB39_49
.LBB39_72:
	mov	qword ptr [rbp - 80], rsi
	mov	qword ptr [rbp - 72], rdi
	mov	ecx, esi
	lea	rax, [rip + .LJTI39_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB39_73:
	mov	edx, 1
	mov	rdi, rcx
	jmp	.LBB39_50
.LBB39_74:
	mov	edx, 6
	jmp	.LBB39_50
.LBB39_75:
	sar	rsi, 32
	mov	edx, 3
	mov	rdi, rsi
	jmp	.LBB39_50
.LBB39_76:
	mov	edx, 4
	jmp	.LBB39_50
.LBB39_77:
	mov	edx, 2
	mov	rdi, qword ptr [rbp - 76]
	jmp	.LBB39_50
.LBB39_78:
	mov	edx, 5
	xor	edi, edi
	jmp	.LBB39_50
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?dtor$57@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$57@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?dtor$57@?0?__rjc_fastMap_checked_scalar@4HA"
.LBB39_57:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	lea	rcx, [rbp - 8]
	call	_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?catch$58@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$58@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?catch$58@?0?__rjc_fastMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB39_58:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 56]
.Ltmp102:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 32], rax
	mov	qword ptr [rbp + 40], rdx
.Ltmp103:
	vmovaps	xmm6, xmmword ptr [rsp + 32]
	lea	rax, [rip + .LBB39_63]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?catch$60@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$60@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?catch$60@?0?__rjc_fastMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB39_60:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?catch$61@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$61@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?catch$61@?0?__rjc_fastMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB39_61:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
.Ltmp100:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 32], rax
	mov	qword ptr [rbp + 40], rdx
.Ltmp101:
	vmovaps	xmm6, xmmword ptr [rsp + 32]
	lea	rax, [rip + .LBB39_63]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?dtor$79@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$79@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?dtor$79@?0?__rjc_fastMap_checked_scalar@4HA"
.LBB39_79:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovaps	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rax, qword ptr [rbp + 40]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB39_81
	mov	rax, qword ptr [rbp + 40]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB39_81:
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?catch$82@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$82@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?catch$82@?0?__rjc_fastMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB39_82:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?dtor$83@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$83@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?dtor$83@?0?__rjc_fastMap_checked_scalar@4HA"
.LBB39_83:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovaps	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 32]
	mov	rdx, qword ptr [rbp + 40]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.def	"?catch$84@?0?__rjc_fastMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$84@?0?__rjc_fastMap_checked_scalar@4HA":
.seh_proc "?catch$84@?0?__rjc_fastMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB39_84:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end14:
	.section	.rdata,"dr",associative,__rjc_fastMap_checked_scalar,unique,42
	.p2align	2, 0x0
.LJTI39_0:
	.long	.LBB39_73-.LJTI39_0
	.long	.LBB39_77-.LJTI39_0
	.long	.LBB39_75-.LJTI39_0
	.long	.LBB39_76-.LJTI39_0
	.long	.LBB39_74-.LJTI39_0
	.long	.LBB39_78-.LJTI39_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_fastMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_fastMap_checked_scalar,unique,14
	.p2align	2, 0x0
$cppxdata$__rjc_fastMap_checked_scalar:
	.long	429065506
	.long	11
	.long	$stateUnwindMap$__rjc_fastMap_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_fastMap_checked_scalar@IMGREL
	.long	18
	.long	$ip2state$__rjc_fastMap_checked_scalar@IMGREL
	.long	176
	.long	0
	.long	1
$stateUnwindMap$__rjc_fastMap_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$79@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$83@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$57@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_fastMap_checked_scalar:
	.long	3
	.long	4
	.long	9
	.long	2
	.long	$handlerMap$0$__rjc_fastMap_checked_scalar@IMGREL
	.long	6
	.long	6
	.long	7
	.long	1
	.long	$handlerMap$1$__rjc_fastMap_checked_scalar@IMGREL
	.long	8
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$2$__rjc_fastMap_checked_scalar@IMGREL
	.long	0
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$3$__rjc_fastMap_checked_scalar@IMGREL
$handlerMap$0$__rjc_fastMap_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	184
	.long	"?catch$58@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	136
	.long	64
	.long	0
	.long	0
	.long	"?catch$61@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$1$__rjc_fastMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$60@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$2$__rjc_fastMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$82@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$3$__rjc_fastMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$84@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	136
$ip2state$__rjc_fastMap_checked_scalar:
	.long	.Lfunc_begin14@IMGREL
	.long	-1
	.long	.Ltmp88@IMGREL+1
	.long	3
	.long	.Ltmp92@IMGREL+1
	.long	4
	.long	.Ltmp86@IMGREL+1
	.long	0
	.long	.Ltmp90@IMGREL+1
	.long	3
	.long	.Ltmp94@IMGREL+1
	.long	4
	.long	.Ltmp104@IMGREL+1
	.long	2
	.long	.Ltmp106@IMGREL+1
	.long	1
	.long	.Ltmp107@IMGREL+1
	.long	-1
	.long	"?catch$58@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp102@IMGREL+1
	.long	6
	.long	.Ltmp103@IMGREL+1
	.long	5
	.long	"?catch$60@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	7
	.long	"?catch$61@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp100@IMGREL+1
	.long	8
	.long	.Ltmp101@IMGREL+1
	.long	5
	.long	"?catch$82@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	9
	.long	"?catch$84@?0?__rjc_fastMap_checked_scalar@4HA"@IMGREL
	.long	10
	.section	.text,"xr",one_only,__rjc_fastMap_checked_scalar,unique,41

	.def	__rjc_hashMap_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.globl	__rjc_hashMap_checked_scalar
	.p2align	4
__rjc_hashMap_checked_scalar:
.Lfunc_begin15:
.seh_proc __rjc_hashMap_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 216
	.seh_stackalloc 216
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	vmovdqa	xmmword ptr [rbp + 64], xmm6
	.seh_savexmm xmm6, 192
	.seh_endprologue
	mov	qword ptr [rbp + 48], -2
	mov	rsi, rdx
	mov	qword ptr [rbp - 64], rcx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB40_51
.LBB40_1:
.Ltmp110:
	call	_ZN3std4hash6random11RandomState3new4KEYS29_$u7b$$u7b$constant$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$51__RUST_STD_INTERNAL_VAL$u7b$$u7b$tls.shim$u7d$$u7d$17h7dd6df5c46980345E
.Ltmp111:
	mov	rdi, rax
	cmp	byte ptr [rax + 16], 1
	jne	.LBB40_52
	mov	rax, qword ptr [rdi]
	mov	rdx, qword ptr [rdi + 8]
.LBB40_4:
	lea	rcx, [rax + 1]
	mov	qword ptr [rdi], rcx
	mov	qword ptr [rbp - 32], 0
	mov	qword ptr [rbp - 24], rax
	mov	qword ptr [rbp - 16], rdx
	vmovdqu	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.26]
	vmovdqu	ymmword ptr [rbp - 8], ymm0
.Ltmp114:
	vzeroupper
	call	_ZN3std4hash6random11RandomState3new4KEYS29_$u7b$$u7b$constant$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$51__RUST_STD_INTERNAL_VAL$u7b$$u7b$tls.shim$u7d$$u7d$17h7dd6df5c46980345E
.Ltmp115:
	mov	r14, rax
	cmp	byte ptr [rax + 16], 1
	jne	.LBB40_54
	mov	rdi, qword ptr [r14]
	mov	rbx, qword ptr [r14 + 8]
.LBB40_7:
	lea	rax, [rdi + 1]
	mov	qword ptr [r14], rax
	mov	rdx, qword ptr [rbp]
	test	rdx, rdx
	je	.LBB40_10
	mov	rax, rdx
	shl	rax, 4
	add	rdx, rax
	add	rdx, 33
	je	.LBB40_10
	mov	rcx, qword ptr [rbp - 8]
	sub	rcx, rax
	add	rcx, -16
	mov	r8d, 16
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB40_10:
	mov	qword ptr [rbp - 32], 0
	mov	qword ptr [rbp - 24], rdi
	mov	qword ptr [rbp - 16], rbx
	lea	rax, [rbp - 8]
	vmovdqu	ymm0, ymmword ptr [rip + anon.f70445cad79adf6c0f912f891859e773.26]
	vmovdqu	ymmword ptr [rax], ymm0
	mov	r12d, 1
	vpcmpeqd	xmm6, xmm6, xmm6
	xor	r13d, r13d
	cmp	r13d, esi
	jge	.LBB40_26
	.p2align	4
.LBB40_11:
	imul	r12d, r12d, 1103515245
	add	r12d, 12345
	mov	r15d, r12d
	shr	r15d, 8
	mov	dword ptr [rbp + 28], r15d
	mov	r14, qword ptr [rbp + 16]
	test	r14, r14
	je	.LBB40_18
	lea	rcx, [rbp - 32]
	lea	rdx, [rbp + 28]
	vzeroupper
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	r8, rax
	shr	r8, 57
	mov	rcx, qword ptr [rbp - 8]
	mov	rdx, qword ptr [rbp]
	vmovd	xmm0, r8d
	vpbroadcastb	xmm0, xmm0
	lea	rdi, [rcx - 16]
	xor	r9d, r9d
.LBB40_13:
	and	rax, rdx
	vmovdqu	xmm1, xmmword ptr [rcx + rax]
	vpcmpeqb	xmm2, xmm1, xmm0
	vpmovmskb	r10d, xmm2
	test	r10d, r10d
	je	.LBB40_16
.LBB40_14:
	xor	r11d, r11d
	tzcnt	r11d, r10d
	add	r11, rax
	and	r11, rdx
	shl	r11, 4
	mov	r8, rdi
	sub	r8, r11
	cmp	r15d, dword ptr [r8]
	je	.LBB40_19
	lea	r8d, [r10 - 1]
	and	r8w, r10w
	mov	r10d, r8d
	jne	.LBB40_14
	.p2align	4
.LBB40_16:
	vpcmpeqb	xmm1, xmm1, xmm6
	vpmovmskb	r8d, xmm1
	test	r8d, r8d
	jne	.LBB40_18
	add	rax, r9
	add	rax, 16
	add	r9, 16
	jmp	.LBB40_13
	.p2align	4
.LBB40_18:
	cmp	qword ptr [rbp + 8], 0
	je	.LBB40_21
.LBB40_19:
.Ltmp120:
	mov	r8d, r13d
	lea	rcx, [rbp - 32]
	mov	edx, r15d
	vzeroupper
	call	_ZN9hashbrown3map28HashMap$LT$K$C$V$C$S$C$A$GT$6insert17h2d3b20ec8e2649fbE
.Ltmp121:
	mov	rbx, rax
	inc	r13d
	cmp	r13d, esi
	jl	.LBB40_11
	jmp	.LBB40_26
.LBB40_21:
.Ltmp118:
	mov	edx, 1
	lea	rcx, [rbp - 8]
	lea	r8, [rbp - 32]
	xor	r9d, r9d
	vzeroupper
	call	_ZN9hashbrown3raw21RawTable$LT$T$C$A$GT$14reserve_rehash17h70472759cb265bcdE
.Ltmp119:
	movabs	rcx, -9223372036854775807
	cmp	rax, rcx
	je	.LBB40_19
	cmp	r14, -1
	je	.LBB40_56
	mov	rdi, r14
	shl	rdi, 4
	add	rdi, 16
	mov	rax, rdi
	shr	rax, 63
	movabs	rcx, 1152921504606846975
	cmp	r14, rcx
	lea	rax, [rax + rax + 3]
	mov	esi, 5
	cmovb	rsi, rax
.LBB40_25:
	movabs	rax, -4294967296
	and	rbx, rax
	jmp	.LBB40_45
.LBB40_26:
	mov	rcx, qword ptr [rbp + 16]
	test	esi, esi
	mov	qword ptr [rbp - 56], rcx
	jle	.LBB40_37
	test	rcx, rcx
	je	.LBB40_38
	mov	rax, qword ptr [rbp - 8]
	mov	r12, qword ptr [rbp]
	lea	rcx, [rax - 16]
	mov	qword ptr [rbp + 40], rcx
	mov	rdi, rax
	add	rax, -8
	mov	qword ptr [rbp + 32], rax
	mov	ebx, 1
	xor	r14d, r14d
	vpcmpeqd	xmm6, xmm6, xmm6
	xor	ecx, ecx
	jmp	.LBB40_36
	.p2align	4
.LBB40_29:
	and	rax, r12
	vmovdqu	xmm1, xmmword ptr [rdi + rax]
	vpcmpeqb	xmm2, xmm1, xmm0
	vpmovmskb	ecx, xmm2
	test	ecx, ecx
	je	.LBB40_32
.LBB40_30:
	xor	r8d, r8d
	tzcnt	r8d, ecx
	add	r8, rax
	and	r8, r12
	mov	r9, r8
	shl	r9, 4
	mov	r10, qword ptr [rbp + 40]
	sub	r10, r9
	cmp	r15d, dword ptr [r10]
	je	.LBB40_34
	lea	r8d, [rcx - 1]
	and	r8w, cx
	mov	ecx, r8d
	jne	.LBB40_30
	.p2align	4
.LBB40_32:
	vpcmpeqb	xmm1, xmm1, xmm6
	vpmovmskb	r8d, xmm1
	mov	rcx, -1
	test	r8d, r8d
	jne	.LBB40_35
	add	rax, rdx
	add	rax, 16
	add	rdx, 16
	jmp	.LBB40_29
	.p2align	4
.LBB40_34:
	neg	r8
	shl	r8, 4
	mov	rax, qword ptr [rbp + 32]
	mov	rcx, qword ptr [rax + r8]
.LBB40_35:
	add	rcx, r13
	inc	r14d
	cmp	r14d, esi
	je	.LBB40_44
.LBB40_36:
	imul	ebx, ebx, 1103515245
	add	ebx, 12345
	mov	eax, ebx
	shr	eax, 8
	mov	r15d, r14d
	and	r15d, 1
	neg	r15d
	xor	r15d, eax
	mov	r13, rcx
	shl	r13, 5
	sub	r13, rcx
	lea	rcx, [rbp - 32]
	mov	qword ptr [rbp - 48], rcx
	mov	dword ptr [rbp - 40], r15d
	lea	rdx, [rbp - 40]
	vzeroupper
	call	_ZN4core4hash11BuildHasher8hash_one17h681b89704cee3a5bE
	mov	rcx, rax
	shr	rcx, 57
	vmovd	xmm0, ecx
	vpbroadcastb	xmm0, xmm0
	xor	edx, edx
	jmp	.LBB40_29
.LBB40_37:
	xor	ecx, ecx
	jmp	.LBB40_44
.LBB40_38:
	mov	eax, esi
	and	eax, 7
	cmp	esi, 8
	jae	.LBB40_40
	xor	ecx, ecx
	jmp	.LBB40_42
.LBB40_40:
	and	esi, 2147483640
	xor	ecx, ecx
	movabs	rdx, 852891037441
	movabs	r8, -28429701248
	.p2align	4
.LBB40_41:
	imul	rcx, rdx
	add	rcx, r8
	add	esi, -8
	jne	.LBB40_41
.LBB40_42:
	test	eax, eax
	je	.LBB40_44
	.p2align	4
.LBB40_43:
	mov	rdx, rcx
	shl	rdx, 5
	not	rcx
	add	rcx, rdx
	dec	eax
	jne	.LBB40_43
.LBB40_44:
	mov	rdi, qword ptr [rbp - 56]
	add	rdi, rcx
	mov	esi, 6
	xor	ebx, ebx
.LBB40_45:
	mov	rdx, qword ptr [rbp]
	test	rdx, rdx
	je	.LBB40_48
	mov	rax, rdx
	shl	rax, 4
	add	rdx, rax
	add	rdx, 33
	je	.LBB40_48
	mov	rcx, qword ptr [rbp - 8]
	sub	rcx, rax
	add	rcx, -16
	mov	r8d, 16
	vzeroupper
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB40_48:
	or	rsi, rbx
	cmp	esi, 6
	jne	.LBB40_72
.LBB40_49:
	xor	edx, edx
.LBB40_50:
	mov	rax, qword ptr [rbp - 64]
	mov	qword ptr [rax], rdi
	mov	qword ptr [rax + 8], rdx
	vmovaps	xmm6, xmmword ptr [rbp + 64]
	.seh_startepilogue
	add	rsp, 216
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	vzeroupper
	ret
.LBB40_51:
	mov	byte ptr [rbp - 48], 1
	lea	rax, [rbp - 48]
	mov	qword ptr [rbp - 32], rax
.Ltmp108:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.55]
	lea	r8, [rbp - 32]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp109:
	jmp	.LBB40_1
.LBB40_52:
.Ltmp112:
	call	_ZN3std3sys6random19hashmap_random_keys17h8b2446a0aa56b54dE
.Ltmp113:
	mov	qword ptr [rdi], rax
	mov	qword ptr [rdi + 8], rdx
	mov	byte ptr [rdi + 16], 1
	jmp	.LBB40_4
.LBB40_54:
.Ltmp116:
	call	_ZN3std3sys6random19hashmap_random_keys17h8b2446a0aa56b54dE
.Ltmp117:
	mov	rdi, rax
	mov	rbx, rdx
	mov	qword ptr [r14], rax
	mov	qword ptr [r14 + 8], rdx
	mov	byte ptr [r14 + 16], 1
	jmp	.LBB40_7
.LBB40_56:
	mov	esi, 5
	jmp	.LBB40_25
.LBB40_63:
$ehgcr_40_63:
.Ltmp126:
	lea	rcx, [rbp - 48]
	mov	rdx, qword ptr [rbp + 32]
	mov	rax, qword ptr [rbp + 40]
	call	qword ptr [rax + 24]
.Ltmp127:
	vmovdqa	xmm0, xmmword ptr [rbp - 48]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB40_66
	mov	rcx, qword ptr [rbp + 32]
	mov	edi, dword ptr [rcx]
	mov	esi, dword ptr [rcx + 4]
	mov	rbx, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rsi, 32
	jmp	.LBB40_71
.LBB40_66:
	mov	rax, qword ptr [rbp + 40]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB40_68
.Ltmp128:
	mov	rcx, qword ptr [rbp + 32]
	call	rax
.Ltmp129:
.LBB40_68:
	mov	rax, qword ptr [rbp + 40]
	mov	rdx, qword ptr [rax + 8]
	mov	edi, 5
	test	rdx, rdx
	je	.LBB40_70
	mov	rax, qword ptr [rbp + 40]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB40_70:
	xor	esi, esi
.LBB40_71:
	or	rsi, rdi
	mov	rdi, rbx
	cmp	esi, 6
	je	.LBB40_49
.LBB40_72:
	mov	qword ptr [rbp - 80], rsi
	mov	qword ptr [rbp - 72], rdi
	mov	ecx, esi
	lea	rax, [rip + .LJTI40_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB40_73:
	mov	edx, 1
	mov	rdi, rcx
	jmp	.LBB40_50
.LBB40_74:
	mov	edx, 6
	jmp	.LBB40_50
.LBB40_75:
	sar	rsi, 32
	mov	edx, 3
	mov	rdi, rsi
	jmp	.LBB40_50
.LBB40_76:
	mov	edx, 4
	jmp	.LBB40_50
.LBB40_77:
	mov	edx, 2
	mov	rdi, qword ptr [rbp - 76]
	jmp	.LBB40_50
.LBB40_78:
	mov	edx, 5
	xor	edi, edi
	jmp	.LBB40_50
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?dtor$57@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$57@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?dtor$57@?0?__rjc_hashMap_checked_scalar@4HA"
.LBB40_57:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	lea	rcx, [rbp - 8]
	call	_ZN79_$LT$hashbrown..raw..RawTable$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17hb59886ec1cc4e218E
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?catch$58@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$58@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?catch$58@?0?__rjc_hashMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB40_58:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 56]
.Ltmp124:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 32], rax
	mov	qword ptr [rbp + 40], rdx
.Ltmp125:
	vmovaps	xmm6, xmmword ptr [rsp + 32]
	lea	rax, [rip + .LBB40_63]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?catch$60@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$60@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?catch$60@?0?__rjc_hashMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB40_60:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?catch$61@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$61@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?catch$61@?0?__rjc_hashMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB40_61:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
.Ltmp122:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 32], rax
	mov	qword ptr [rbp + 40], rdx
.Ltmp123:
	vmovaps	xmm6, xmmword ptr [rsp + 32]
	lea	rax, [rip + .LBB40_63]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?dtor$79@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$79@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?dtor$79@?0?__rjc_hashMap_checked_scalar@4HA"
.LBB40_79:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovaps	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rax, qword ptr [rbp + 40]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB40_81
	mov	rax, qword ptr [rbp + 40]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 32]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB40_81:
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?catch$82@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$82@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?catch$82@?0?__rjc_hashMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB40_82:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?dtor$83@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$83@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?dtor$83@?0?__rjc_hashMap_checked_scalar@4HA"
.LBB40_83:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovaps	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 32]
	mov	rdx, qword ptr [rbp + 40]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	vmovdqa	xmm6, xmmword ptr [rsp + 32]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.def	"?catch$84@?0?__rjc_hashMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$84@?0?__rjc_hashMap_checked_scalar@4HA":
.seh_proc "?catch$84@?0?__rjc_hashMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB40_84:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	vmovdqa	xmmword ptr [rsp + 32], xmm6
	.seh_savexmm xmm6, 32
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end15:
	.section	.rdata,"dr",associative,__rjc_hashMap_checked_scalar,unique,44
	.p2align	2, 0x0
.LJTI40_0:
	.long	.LBB40_73-.LJTI40_0
	.long	.LBB40_77-.LJTI40_0
	.long	.LBB40_75-.LJTI40_0
	.long	.LBB40_76-.LJTI40_0
	.long	.LBB40_74-.LJTI40_0
	.long	.LBB40_78-.LJTI40_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_hashMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_hashMap_checked_scalar,unique,15
	.p2align	2, 0x0
$cppxdata$__rjc_hashMap_checked_scalar:
	.long	429065506
	.long	11
	.long	$stateUnwindMap$__rjc_hashMap_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_hashMap_checked_scalar@IMGREL
	.long	18
	.long	$ip2state$__rjc_hashMap_checked_scalar@IMGREL
	.long	176
	.long	0
	.long	1
$stateUnwindMap$__rjc_hashMap_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$79@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$83@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$57@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_hashMap_checked_scalar:
	.long	3
	.long	4
	.long	9
	.long	2
	.long	$handlerMap$0$__rjc_hashMap_checked_scalar@IMGREL
	.long	6
	.long	6
	.long	7
	.long	1
	.long	$handlerMap$1$__rjc_hashMap_checked_scalar@IMGREL
	.long	8
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$2$__rjc_hashMap_checked_scalar@IMGREL
	.long	0
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$3$__rjc_hashMap_checked_scalar@IMGREL
$handlerMap$0$__rjc_hashMap_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	184
	.long	"?catch$58@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	136
	.long	64
	.long	0
	.long	0
	.long	"?catch$61@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$1$__rjc_hashMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$60@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$2$__rjc_hashMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$82@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$3$__rjc_hashMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$84@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	136
$ip2state$__rjc_hashMap_checked_scalar:
	.long	.Lfunc_begin15@IMGREL
	.long	-1
	.long	.Ltmp110@IMGREL+1
	.long	3
	.long	.Ltmp114@IMGREL+1
	.long	4
	.long	.Ltmp108@IMGREL+1
	.long	0
	.long	.Ltmp112@IMGREL+1
	.long	3
	.long	.Ltmp116@IMGREL+1
	.long	4
	.long	.Ltmp126@IMGREL+1
	.long	2
	.long	.Ltmp128@IMGREL+1
	.long	1
	.long	.Ltmp129@IMGREL+1
	.long	-1
	.long	"?catch$58@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp124@IMGREL+1
	.long	6
	.long	.Ltmp125@IMGREL+1
	.long	5
	.long	"?catch$60@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	7
	.long	"?catch$61@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp122@IMGREL+1
	.long	8
	.long	.Ltmp123@IMGREL+1
	.long	5
	.long	"?catch$82@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	9
	.long	"?catch$84@?0?__rjc_hashMap_checked_scalar@4HA"@IMGREL
	.long	10
	.section	.text,"xr",one_only,__rjc_hashMap_checked_scalar,unique,43

	.def	__rjc_heap_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.globl	__rjc_heap_checked_scalar
	.p2align	4
__rjc_heap_checked_scalar:
.Lfunc_begin16:
.seh_proc __rjc_heap_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 168
	.seh_stackalloc 168
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 24], -2
	mov	qword ptr [rbp], rcx
	mov	qword ptr [rbp - 32], rdx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB41_38
.LBB41_1:
	mov	r15d, dword ptr [rbp - 32]
	mov	qword ptr [rbp - 24], 0
	mov	qword ptr [rbp - 16], 4
	mov	qword ptr [rbp - 8], 0
	xor	r12d, r12d
	mov	r13d, 1
	lea	rsi, [rbp - 64]
	lea	rdi, [rbp - 24]
	jmp	.LBB41_4
	.p2align	4
.LBB41_2:
	xor	edx, edx
.LBB41_3:
	mov	dword ptr [rax + 4*rdx], ecx
	inc	r12d
.LBB41_4:
	cmp	r12d, r15d
	jge	.LBB41_14
	mov	r14, qword ptr [rbp - 24]
	mov	rbx, qword ptr [rbp - 8]
	cmp	r14, rbx
	je	.LBB41_12
	cmp	rbx, r14
	jne	.LBB41_8
.LBB41_7:
.Ltmp134:
	mov	rcx, rdi
	call	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
.Ltmp135:
.LBB41_8:
	imul	r13d, r13d, 1103515245
	add	r13d, 12345
	mov	eax, r13d
	shr	eax, 8
	mov	rcx, qword ptr [rbp - 16]
	mov	dword ptr [rcx + 4*rbx], eax
	lea	rax, [rbx + 1]
	mov	qword ptr [rbp - 8], rax
	mov	rax, qword ptr [rbp - 16]
	mov	ecx, dword ptr [rax + 4*rbx]
	test	rbx, rbx
	je	.LBB41_2
	.p2align	4
.LBB41_9:
	lea	r8, [rbx - 1]
	mov	rdx, r8
	shr	rdx
	mov	r9d, dword ptr [rax + 4*rdx]
	cmp	ecx, r9d
	jle	.LBB41_11
	mov	dword ptr [rax + 4*rbx], r9d
	mov	rbx, rdx
	cmp	r8, 2
	jae	.LBB41_9
	jmp	.LBB41_3
	.p2align	4
.LBB41_11:
	mov	rdx, rbx
	jmp	.LBB41_3
.LBB41_12:
	lea	r14, [rbx + rbx]
	cmp	r14, 5
	mov	eax, 4
	cmovb	r14, rax
	mov	r8, qword ptr [rbp - 16]
	mov	qword ptr [rsp + 40], 4
	mov	qword ptr [rsp + 32], 4
	mov	rcx, rsi
	mov	rdx, rbx
	mov	r9, r14
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rbp - 64], 1
	je	.LBB41_37
	mov	rax, qword ptr [rbp - 56]
	mov	qword ptr [rbp - 16], rax
	mov	qword ptr [rbp - 24], r14
	mov	rbx, qword ptr [rbp - 8]
	cmp	rbx, r14
	je	.LBB41_7
	jmp	.LBB41_8
.LBB41_14:
	mov	edi, 6
	xor	eax, eax
	test	r15d, r15d
	jle	.LBB41_31
	mov	rcx, qword ptr [rbp - 16]
	mov	r10, qword ptr [rbp - 8]
	xor	esi, esi
	mov	rdx, r10
	jmp	.LBB41_19
	.p2align	4
.LBB41_16:
	mov	r10, r11
.LBB41_17:
	mov	dword ptr [rcx + 4*r10], r9d
.LBB41_18:
	mov	r9, rsi
	shl	r9, 5
	sub	r9, rsi
	movsxd	rsi, r8d
	add	rsi, r9
	inc	eax
	mov	r10, rdx
	cmp	eax, r15d
	je	.LBB41_32
.LBB41_19:
	sub	rdx, 1
	jb	.LBB41_39
	mov	qword ptr [rbp - 8], rdx
	mov	r9d, dword ptr [rcx + 4*rdx]
	je	.LBB41_23
	mov	r8d, dword ptr [rcx]
	mov	dword ptr [rcx], r9d
	mov	r11, rdx
	sub	r11, 2
	mov	r14d, 0
	cmovae	r14, r11
	mov	ebx, 1
	cmp	r10, 4
	jae	.LBB41_24
	mov	r11d, 0
	mov	r10d, 0
	cmp	rdx, 2
	jne	.LBB41_17
	jmp	.LBB41_27
	.p2align	4
.LBB41_23:
	mov	r8d, r9d
	jmp	.LBB41_18
	.p2align	4
.LBB41_24:
	xor	r11d, r11d
	.p2align	4
.LBB41_25:
	mov	r12, r11
	mov	r13d, dword ptr [rcx + 4*rbx]
	xor	r11d, r11d
	cmp	r13d, dword ptr [rcx + 4*rbx + 4]
	setle	r11b
	add	r11, rbx
	mov	ebx, dword ptr [rcx + 4*r11]
	mov	dword ptr [rcx + 4*r12], ebx
	lea	r12, [r11 + r11]
	lea	rbx, [2*r11 + 1]
	cmp	r12, r14
	jb	.LBB41_25
	add	r10, -3
	cmp	r12, r10
	jne	.LBB41_28
.LBB41_27:
	mov	r10d, dword ptr [rcx + 4*rbx]
	mov	dword ptr [rcx + 4*r11], r10d
	mov	dword ptr [rcx + 4*rbx], r9d
	mov	r11, rbx
	jmp	.LBB41_29
.LBB41_28:
	mov	dword ptr [rcx + 4*r11], r9d
	.p2align	4
.LBB41_29:
	lea	rbx, [r11 - 1]
	mov	r10, rbx
	shr	r10
	mov	r14d, dword ptr [rcx + 4*r10]
	cmp	r9d, r14d
	jle	.LBB41_16
	mov	dword ptr [rcx + 4*r11], r14d
	mov	r11, r10
	cmp	rbx, 2
	jae	.LBB41_29
	jmp	.LBB41_17
.LBB41_31:
	xor	esi, esi
.LBB41_32:
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	je	.LBB41_34
.LBB41_33:
	mov	rcx, qword ptr [rbp - 16]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB41_34:
	movabs	rax, -4294967296
	lea	rcx, [rbp - 32]
	and	rcx, rax
	or	rdi, rcx
	cmp	edi, 6
	jne	.LBB41_58
.LBB41_35:
	xor	edx, edx
.LBB41_36:
	mov	rax, qword ptr [rbp]
	mov	qword ptr [rax], rsi
	mov	qword ptr [rax + 8], rdx
	.seh_startepilogue
	add	rsp, 168
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB41_37:
	lea	rsi, [4*rbx + 4]
	mov	rax, rsi
	shr	rax, 63
	lea	rdi, [2*rax + 3]
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	jne	.LBB41_33
	jmp	.LBB41_34
.LBB41_38:
	mov	byte ptr [rbp - 24], 1
	lea	rax, [rbp - 24]
	mov	qword ptr [rbp - 64], rax
.Ltmp130:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.53]
	lea	r8, [rbp - 64]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp131:
	jmp	.LBB41_1
.LBB41_39:
.Ltmp132:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.14]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
.Ltmp133:
	ud2
.LBB41_49:
$ehgcr_41_49:
.Ltmp140:
	lea	rcx, [rbp - 64]
	mov	rdx, qword ptr [rbp + 8]
	mov	rax, qword ptr [rbp + 16]
	call	qword ptr [rax + 24]
.Ltmp141:
	vmovdqa	xmm0, xmmword ptr [rbp - 64]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB41_52
	mov	rcx, qword ptr [rbp + 8]
	mov	ebx, dword ptr [rcx]
	mov	edi, dword ptr [rcx + 4]
	mov	rsi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rdi, 32
	jmp	.LBB41_57
.LBB41_52:
	mov	rax, qword ptr [rbp + 16]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB41_54
.Ltmp142:
	mov	rcx, qword ptr [rbp + 8]
	call	rax
.Ltmp143:
.LBB41_54:
	mov	rax, qword ptr [rbp + 16]
	mov	rdx, qword ptr [rax + 8]
	mov	ebx, 5
	test	rdx, rdx
	je	.LBB41_56
	mov	rax, qword ptr [rbp + 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB41_56:
	xor	edi, edi
.LBB41_57:
	or	rdi, rbx
	cmp	edi, 6
	je	.LBB41_35
.LBB41_58:
	mov	qword ptr [rbp - 80], rdi
	mov	qword ptr [rbp - 72], rsi
	mov	ecx, edi
	lea	rax, [rip + .LJTI41_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB41_59:
	mov	edx, 1
	mov	rsi, rcx
	jmp	.LBB41_36
.LBB41_60:
	mov	edx, 6
	jmp	.LBB41_36
.LBB41_61:
	sar	rdi, 32
	mov	edx, 3
	mov	rsi, rdi
	jmp	.LBB41_36
.LBB41_62:
	mov	edx, 4
	jmp	.LBB41_36
.LBB41_63:
	mov	edx, 2
	mov	rsi, qword ptr [rbp - 76]
	jmp	.LBB41_36
.LBB41_64:
	mov	edx, 5
	xor	esi, esi
	jmp	.LBB41_36
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?dtor$41@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$41@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?dtor$41@?0?__rjc_heap_checked_scalar@4HA"
.LBB41_41:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	je	.LBB41_43
	mov	rcx, qword ptr [rbp - 16]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB41_43:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?catch$44@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$44@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?catch$44@?0?__rjc_heap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB41_44:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
.Ltmp136:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 8], rax
	mov	qword ptr [rbp + 16], rdx
.Ltmp137:
	lea	rax, [rip + .LBB41_49]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?catch$46@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$46@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?catch$46@?0?__rjc_heap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB41_46:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?catch$47@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$47@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?catch$47@?0?__rjc_heap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB41_47:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 32]
.Ltmp138:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 8], rax
	mov	qword ptr [rbp + 16], rdx
.Ltmp139:
	lea	rax, [rip + .LBB41_49]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?dtor$65@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$65@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?dtor$65@?0?__rjc_heap_checked_scalar@4HA"
.LBB41_65:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp + 16]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB41_67
	mov	rax, qword ptr [rbp + 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB41_67:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?catch$68@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$68@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?catch$68@?0?__rjc_heap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB41_68:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?dtor$69@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$69@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?dtor$69@?0?__rjc_heap_checked_scalar@4HA"
.LBB41_69:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 8]
	mov	rdx, qword ptr [rbp + 16]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.def	"?catch$70@?0?__rjc_heap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$70@?0?__rjc_heap_checked_scalar@4HA":
.seh_proc "?catch$70@?0?__rjc_heap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB41_70:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end16:
	.section	.rdata,"dr",associative,__rjc_heap_checked_scalar,unique,46
	.p2align	2, 0x0
.LJTI41_0:
	.long	.LBB41_59-.LJTI41_0
	.long	.LBB41_63-.LJTI41_0
	.long	.LBB41_61-.LJTI41_0
	.long	.LBB41_62-.LJTI41_0
	.long	.LBB41_60-.LJTI41_0
	.long	.LBB41_64-.LJTI41_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_heap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_heap_checked_scalar,unique,16
	.p2align	2, 0x0
$cppxdata$__rjc_heap_checked_scalar:
	.long	429065506
	.long	11
	.long	$stateUnwindMap$__rjc_heap_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_heap_checked_scalar@IMGREL
	.long	16
	.long	$ip2state$__rjc_heap_checked_scalar@IMGREL
	.long	152
	.long	0
	.long	1
$stateUnwindMap$__rjc_heap_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$65@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$69@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$41@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_heap_checked_scalar:
	.long	3
	.long	4
	.long	9
	.long	2
	.long	$handlerMap$0$__rjc_heap_checked_scalar@IMGREL
	.long	6
	.long	6
	.long	7
	.long	1
	.long	$handlerMap$1$__rjc_heap_checked_scalar@IMGREL
	.long	8
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$2$__rjc_heap_checked_scalar@IMGREL
	.long	0
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$3$__rjc_heap_checked_scalar@IMGREL
$handlerMap$0$__rjc_heap_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	160
	.long	"?catch$47@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	136
	.long	64
	.long	0
	.long	0
	.long	"?catch$44@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$1$__rjc_heap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$68@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$2$__rjc_heap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$46@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$3$__rjc_heap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$70@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	136
$ip2state$__rjc_heap_checked_scalar:
	.long	.Lfunc_begin16@IMGREL
	.long	-1
	.long	.Ltmp134@IMGREL+1
	.long	4
	.long	.Ltmp130@IMGREL+1
	.long	0
	.long	.Ltmp132@IMGREL+1
	.long	4
	.long	.Ltmp140@IMGREL+1
	.long	2
	.long	.Ltmp142@IMGREL+1
	.long	1
	.long	.Ltmp143@IMGREL+1
	.long	-1
	.long	"?catch$44@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp136@IMGREL+1
	.long	8
	.long	.Ltmp137@IMGREL+1
	.long	5
	.long	"?catch$46@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	9
	.long	"?catch$47@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp138@IMGREL+1
	.long	6
	.long	.Ltmp139@IMGREL+1
	.long	5
	.long	"?catch$68@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	7
	.long	"?catch$70@?0?__rjc_heap_checked_scalar@4HA"@IMGREL
	.long	10
	.section	.text,"xr",one_only,__rjc_heap_checked_scalar,unique,45

	.def	__rjc_linked_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.globl	__rjc_linked_checked_scalar
	.p2align	4
__rjc_linked_checked_scalar:
.Lfunc_begin17:
.seh_proc __rjc_linked_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 152
	.seh_stackalloc 152
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 8], -2
	mov	qword ptr [rbp - 72], rcx
	mov	qword ptr [rbp - 40], rdx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB42_1
.LBB42_2:
	mov	r14d, dword ptr [rbp - 40]
	vpxor	xmm0, xmm0, xmm0
	vmovdqa	xmmword ptr [rbp - 32], xmm0
	mov	qword ptr [rbp - 16], 0
	test	r14d, r14d
	jle	.LBB42_3
	mov	r15d, 1
	xor	edi, edi
	lea	r12, [rbp - 32]
	xor	r13d, r13d
	xor	ebx, ebx
	jmp	.LBB42_5
	.p2align	4
.LBB42_10:
	mov	rbx, rax
	mov	r13, rsi
	dec	r14d
	je	.LBB42_17
.LBB42_5:
	call	_RNvCs1Y7DaGC1cwg_7___rustc35___rust_no_alloc_shim_is_unstable_v2
	mov	ecx, 24
	mov	edx, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc12___rust_alloc
	test	rax, rax
	je	.LBB42_6
	mov	rsi, rax
	imul	r15d, r15d, 1103515245
	add	r15d, 12345
	mov	eax, r15d
	shr	eax, 8
	mov	dword ptr [rsi + 16], eax
	mov	qword ptr [rsi], 0
	mov	qword ptr [rsi + 8], r13
	test	r13, r13
	cmove	r13, r12
	mov	qword ptr [r13], rsi
	lea	rax, [rbx + 1]
	cmp	rax, 1001
	jl	.LBB42_10
	mov	rcx, qword ptr [rbp - 32]
	test	rcx, rcx
	je	.LBB42_25
	mov	rax, qword ptr [rcx]
	mov	qword ptr [rbp - 32], rax
	test	rax, rax
	je	.LBB42_13
	mov	qword ptr [rax + 8], 0
	jmp	.LBB42_15
.LBB42_13:
	xor	esi, esi
.LBB42_15:
	mov	rax, rdi
	shl	rax, 5
	sub	rax, rdi
	movsxd	rdi, dword ptr [rcx + 16]
	add	rdi, rax
	mov	edx, 24
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	r13, rsi
	dec	r14d
	jne	.LBB42_5
.LBB42_17:
	mov	rsi, qword ptr [rbp - 32]
	mov	qword ptr [rbp - 24], r13
	mov	qword ptr [rbp - 16], rbx
	test	rsi, rsi
	je	.LBB42_22
	mov	rax, qword ptr [rsi]
	test	rax, rax
	je	.LBB42_21
	.p2align	4
.LBB42_19:
	mov	rcx, rsi
	mov	rsi, rax
	mov	qword ptr [rax + 8], 0
	mov	edx, 24
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	mov	rax, qword ptr [rsi]
	test	rax, rax
	jne	.LBB42_19
	mov	qword ptr [rbp - 32], 0
.LBB42_21:
	mov	edx, 24
	mov	r8d, 8
	mov	rcx, rsi
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	jmp	.LBB42_22
.LBB42_3:
	xor	edi, edi
	xor	ebx, ebx
.LBB42_22:
	add	rdi, rbx
	movabs	rax, -4294967296
	lea	rsi, [rbp - 40]
	and	rsi, rax
	or	rsi, 6
.LBB42_23:
	cmp	esi, 6
	jne	.LBB42_46
	xor	edx, edx
.LBB42_53:
	mov	rax, qword ptr [rbp - 72]
	mov	qword ptr [rax], rdi
	mov	qword ptr [rax + 8], rdx
	.seh_startepilogue
	add	rsp, 152
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB42_46:
	mov	qword ptr [rbp - 88], rsi
	mov	qword ptr [rbp - 80], rdi
	mov	ecx, esi
	lea	rax, [rip + .LJTI42_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB42_47:
	mov	edx, 1
	mov	rdi, rcx
	jmp	.LBB42_53
.LBB42_51:
	mov	edx, 6
	jmp	.LBB42_53
.LBB42_49:
	sar	rsi, 32
	mov	edx, 3
	mov	rdi, rsi
	jmp	.LBB42_53
.LBB42_50:
	mov	edx, 4
	jmp	.LBB42_53
.LBB42_48:
	mov	edx, 2
	mov	rdi, qword ptr [rbp - 84]
	jmp	.LBB42_53
.LBB42_52:
	mov	edx, 5
	xor	edi, edi
	jmp	.LBB42_53
.LBB42_6:
	mov	qword ptr [rbp - 24], r13
	mov	qword ptr [rbp - 16], rbx
.Ltmp148:
	mov	ecx, 8
	mov	edx, 24
	call	_ZN5alloc5alloc18handle_alloc_error17hb33693e6d983f358E
.Ltmp149:
	jmp	.LBB42_7
.LBB42_1:
	mov	byte ptr [rbp - 64], 1
	lea	rax, [rbp - 64]
	mov	qword ptr [rbp - 32], rax
.Ltmp144:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.58]
	lea	r8, [rbp - 32]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp145:
	jmp	.LBB42_2
.LBB42_25:
	mov	qword ptr [rbp - 24], rsi
	mov	qword ptr [rbp - 16], rax
.Ltmp146:
	lea	rcx, [rip + anon.f70445cad79adf6c0f912f891859e773.14]
	call	_ZN4core6option13unwrap_failed17ha7c10e255df7ffe2E
.Ltmp147:
.LBB42_7:
	ud2
.LBB42_33:
$ehgcr_42_33:
.Ltmp154:
	lea	rcx, [rbp - 64]
	mov	rdx, qword ptr [rbp - 8]
	mov	rax, qword ptr [rbp]
	call	qword ptr [rax + 24]
.Ltmp155:
	vmovdqa	xmm0, xmmword ptr [rbp - 64]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB42_37
	mov	rcx, qword ptr [rbp - 8]
	mov	ebx, dword ptr [rcx]
	mov	esi, dword ptr [rcx + 4]
	mov	rdi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rsi, 32
	or	rsi, rbx
	jmp	.LBB42_23
.LBB42_37:
	mov	rax, qword ptr [rbp]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB42_39
.Ltmp156:
	mov	rcx, qword ptr [rbp - 8]
	call	rax
.Ltmp157:
.LBB42_39:
	mov	rax, qword ptr [rbp]
	mov	rdx, qword ptr [rax + 8]
	mov	ebx, 5
	test	rdx, rdx
	je	.LBB42_40
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB42_40:
	xor	esi, esi
	or	rsi, rbx
	jmp	.LBB42_23
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?dtor$8@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$8@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?dtor$8@?0?__rjc_linked_checked_scalar@4HA"
.LBB42_8:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	lea	rcx, [rbp - 32]
	call	_ZN98_$LT$alloc..collections..linked_list..LinkedList$LT$T$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h3f7c053f946b299fE
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?catch$26@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$26@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?catch$26@?0?__rjc_linked_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB42_26:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?catch$27@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$27@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?catch$27@?0?__rjc_linked_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB42_27:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 16]
.Ltmp152:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 8], rax
	mov	qword ptr [rbp], rdx
.Ltmp153:
	lea	rax, [rip + .LBB42_33]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?catch$29@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$29@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?catch$29@?0?__rjc_linked_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB42_29:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?catch$30@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$30@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?catch$30@?0?__rjc_linked_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB42_30:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
.Ltmp150:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp - 8], rax
	mov	qword ptr [rbp], rdx
.Ltmp151:
	lea	rax, [rip + .LBB42_33]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?dtor$32@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$32@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?dtor$32@?0?__rjc_linked_checked_scalar@4HA"
.LBB42_32:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp - 8]
	mov	rdx, qword ptr [rbp]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?dtor$42@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$42@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?dtor$42@?0?__rjc_linked_checked_scalar@4HA"
.LBB42_42:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB42_44
	mov	rax, qword ptr [rbp]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp - 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB42_44:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.def	"?catch$45@?0?__rjc_linked_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$45@?0?__rjc_linked_checked_scalar@4HA":
.seh_proc "?catch$45@?0?__rjc_linked_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB42_45:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end17:
	.section	.rdata,"dr",associative,__rjc_linked_checked_scalar,unique,48
	.p2align	2, 0x0
.LJTI42_0:
	.long	.LBB42_47-.LJTI42_0
	.long	.LBB42_48-.LJTI42_0
	.long	.LBB42_49-.LJTI42_0
	.long	.LBB42_50-.LJTI42_0
	.long	.LBB42_51-.LJTI42_0
	.long	.LBB42_52-.LJTI42_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_linked_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_linked_checked_scalar,unique,17
	.p2align	2, 0x0
$cppxdata$__rjc_linked_checked_scalar:
	.long	429065506
	.long	11
	.long	$stateUnwindMap$__rjc_linked_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_linked_checked_scalar@IMGREL
	.long	16
	.long	$ip2state$__rjc_linked_checked_scalar@IMGREL
	.long	136
	.long	0
	.long	1
$stateUnwindMap$__rjc_linked_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$42@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$32@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$8@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_linked_checked_scalar:
	.long	3
	.long	4
	.long	9
	.long	2
	.long	$handlerMap$0$__rjc_linked_checked_scalar@IMGREL
	.long	6
	.long	6
	.long	7
	.long	1
	.long	$handlerMap$1$__rjc_linked_checked_scalar@IMGREL
	.long	8
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$2$__rjc_linked_checked_scalar@IMGREL
	.long	0
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$3$__rjc_linked_checked_scalar@IMGREL
$handlerMap$0$__rjc_linked_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	144
	.long	"?catch$27@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	120
	.long	64
	.long	0
	.long	0
	.long	"?catch$30@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$1$__rjc_linked_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$26@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$2$__rjc_linked_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$29@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$3$__rjc_linked_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$45@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	120
$ip2state$__rjc_linked_checked_scalar:
	.long	.Lfunc_begin17@IMGREL
	.long	-1
	.long	.Ltmp148@IMGREL+1
	.long	4
	.long	.Ltmp144@IMGREL+1
	.long	0
	.long	.Ltmp146@IMGREL+1
	.long	4
	.long	.Ltmp154@IMGREL+1
	.long	2
	.long	.Ltmp156@IMGREL+1
	.long	1
	.long	.Ltmp157@IMGREL+1
	.long	-1
	.long	"?catch$26@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	7
	.long	"?catch$27@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp152@IMGREL+1
	.long	6
	.long	.Ltmp153@IMGREL+1
	.long	5
	.long	"?catch$29@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	9
	.long	"?catch$30@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp150@IMGREL+1
	.long	8
	.long	.Ltmp151@IMGREL+1
	.long	5
	.long	"?catch$45@?0?__rjc_linked_checked_scalar@4HA"@IMGREL
	.long	10
	.section	.text,"xr",one_only,__rjc_linked_checked_scalar,unique,47

	.def	__rjc_treeMap_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.globl	__rjc_treeMap_checked_scalar
	.p2align	4
__rjc_treeMap_checked_scalar:
.Lfunc_begin18:
.seh_proc __rjc_treeMap_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 232
	.seh_stackalloc 232
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 88], -2
	mov	qword ptr [rbp + 64], rcx
	mov	qword ptr [rbp + 32], rdx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB43_1
.LBB43_2:
	mov	r14d, dword ptr [rbp + 32]
	mov	qword ptr [rbp + 40], 0
	mov	qword ptr [rbp + 56], 0
.Ltmp160:
	lea	rcx, [rbp + 40]
	call	_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE
.Ltmp161:
	mov	qword ptr [rbp + 40], 0
	mov	qword ptr [rbp + 56], 0
	xor	r15d, r15d
	mov	r12d, 1
	lea	rdi, [rbp - 80]
	lea	rbx, [rbp - 8]
	cmp	r15d, r14d
	jl	.LBB43_19
	jmp	.LBB43_5
	.p2align	4
.LBB43_31:
	mov	qword ptr [rcx + 8*rdx + 8], r8
	inc	r15d
	cmp	r15d, r14d
	jge	.LBB43_5
.LBB43_19:
	imul	r12d, r12d, 1103515245
	add	r12d, 12345
	mov	eax, r12d
	shr	eax, 8
	mov	r8d, r15d
	mov	rcx, qword ptr [rbp + 40]
	test	rcx, rcx
	je	.LBB43_20
	mov	r9, qword ptr [rbp + 48]
.LBB43_24:
	movzx	r10d, word ptr [rcx + 142]
	mov	r11d, r10d
	shl	r11d, 2
	mov	rdx, -1
	.p2align	4
.LBB43_25:
	test	r11, r11
	je	.LBB43_26
	cmp	eax, dword ptr [rcx + 4*rdx + 100]
	setl	sil
	setg	r13b
	sub	r13b, sil
	inc	rdx
	add	r11, -4
	cmp	r13b, 1
	je	.LBB43_25
	movzx	r10d, r13b
	test	r10d, r10d
	je	.LBB43_31
	sub	r9, 1
	jae	.LBB43_30
	jmp	.LBB43_21
	.p2align	4
.LBB43_26:
	mov	rdx, r10
	sub	r9, 1
	jb	.LBB43_21
.LBB43_30:
	mov	rcx, qword ptr [rcx + 8*rdx + 144]
	jmp	.LBB43_24
	.p2align	4
.LBB43_20:
	xor	ecx, ecx
.LBB43_21:
	mov	eax, eax
	lea	r9, [rbp + 40]
	mov	qword ptr [rbp - 8], r9
	mov	qword ptr [rbp], rcx
	mov	qword ptr [rbp + 8], 0
	mov	qword ptr [rbp + 16], rdx
	mov	qword ptr [rbp + 24], rax
.Ltmp164:
	mov	rcx, rdi
	mov	rdx, rbx
	call	_ZN5alloc11collections5btree3map5entry28VacantEntry$LT$K$C$V$C$A$GT$12insert_entry17hc2365fc7f31c0c25E
.Ltmp165:
	inc	r15d
	cmp	r15d, r14d
	jl	.LBB43_19
.LBB43_5:
	test	r14d, r14d
	jle	.LBB43_6
	mov	rax, qword ptr [rbp + 40]
	test	rax, rax
	je	.LBB43_13
	mov	rcx, qword ptr [rbp + 48]
	mov	edx, 1
	xor	r8d, r8d
	xor	esi, esi
	.p2align	4
.LBB43_9:
	imul	edx, edx, 1103515245
	add	edx, 12345
	mov	r9d, edx
	shr	r9d, 8
	mov	r10d, r8d
	and	r10d, 1
	neg	r10d
	xor	r10d, r9d
	mov	r9, rsi
	shl	r9, 5
	sub	r9, rsi
	mov	rsi, rcx
	mov	r11, rax
.LBB43_10:
	movzx	ebx, word ptr [r11 + 142]
	mov	r15d, ebx
	shl	r15d, 2
	mov	rdi, -1
	.p2align	4
.LBB43_11:
	test	r15, r15
	je	.LBB43_12
	cmp	r10d, dword ptr [r11 + 4*rdi + 100]
	setl	r13b
	setg	r12b
	sub	r12b, r13b
	inc	rdi
	add	r15, -4
	cmp	r12b, 1
	je	.LBB43_11
	movzx	ebx, r12b
	test	ebx, ebx
	je	.LBB43_38
	sub	rsi, 1
	jae	.LBB43_36
	jmp	.LBB43_35
	.p2align	4
.LBB43_12:
	mov	rdi, rbx
	sub	rsi, 1
	jb	.LBB43_35
.LBB43_36:
	mov	r11, qword ptr [r11 + 8*rdi + 144]
	jmp	.LBB43_10
	.p2align	4
.LBB43_38:
	mov	rsi, qword ptr [r11 + 8*rdi + 8]
	add	rsi, r9
	inc	r8d
	cmp	r8d, r14d
	jne	.LBB43_9
	jmp	.LBB43_40
.LBB43_35:
	mov	rsi, -1
	add	rsi, r9
	inc	r8d
	cmp	r8d, r14d
	jne	.LBB43_9
	jmp	.LBB43_40
.LBB43_6:
	xor	esi, esi
	jmp	.LBB43_40
.LBB43_13:
	mov	eax, r14d
	and	eax, 7
	cmp	r14d, 8
	jae	.LBB43_15
	xor	esi, esi
	jmp	.LBB43_17
.LBB43_15:
	and	r14d, 2147483640
	xor	esi, esi
	movabs	rcx, 852891037441
	movabs	rdx, -28429701248
	.p2align	4
.LBB43_16:
	imul	rsi, rcx
	add	rsi, rdx
	add	r14d, -8
	jne	.LBB43_16
.LBB43_17:
	test	eax, eax
	je	.LBB43_40
	.p2align	4
.LBB43_18:
	mov	rcx, rsi
	shl	rcx, 5
	not	rsi
	add	rsi, rcx
	dec	eax
	jne	.LBB43_18
.LBB43_40:
	mov	rdi, qword ptr [rbp + 56]
.Ltmp162:
	lea	rcx, [rbp + 40]
	call	_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE
.Ltmp163:
	add	rdi, rsi
	movabs	rax, -4294967296
	lea	rsi, [rbp + 32]
	and	rsi, rax
	or	rsi, 6
.LBB43_42:
	cmp	esi, 6
	jne	.LBB43_64
	xor	edx, edx
.LBB43_71:
	mov	rax, qword ptr [rbp + 64]
	mov	qword ptr [rax], rdi
	mov	qword ptr [rax + 8], rdx
	.seh_startepilogue
	add	rsp, 232
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.LBB43_64:
	mov	qword ptr [rbp - 24], rsi
	mov	qword ptr [rbp - 16], rdi
	mov	ecx, esi
	lea	rax, [rip + .LJTI43_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB43_65:
	mov	edx, 1
	mov	rdi, rcx
	jmp	.LBB43_71
.LBB43_69:
	mov	edx, 6
	jmp	.LBB43_71
.LBB43_67:
	sar	rsi, 32
	mov	edx, 3
	mov	rdi, rsi
	jmp	.LBB43_71
.LBB43_68:
	mov	edx, 4
	jmp	.LBB43_71
.LBB43_66:
	mov	edx, 2
	mov	rdi, qword ptr [rbp - 20]
	jmp	.LBB43_71
.LBB43_70:
	mov	edx, 5
	xor	edi, edi
	jmp	.LBB43_71
.LBB43_1:
	mov	byte ptr [rbp - 80], 1
	lea	rax, [rbp - 80]
	mov	qword ptr [rbp - 8], rax
.Ltmp158:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.60]
	lea	r8, [rbp - 8]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp159:
	jmp	.LBB43_2
.LBB43_51:
$ehgcr_43_51:
.Ltmp170:
	lea	rcx, [rbp - 48]
	mov	rdx, qword ptr [rbp + 72]
	mov	rax, qword ptr [rbp + 80]
	call	qword ptr [rax + 24]
.Ltmp171:
	vmovdqa	xmm0, xmmword ptr [rbp - 48]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB43_55
	mov	rcx, qword ptr [rbp + 72]
	mov	ebx, dword ptr [rcx]
	mov	esi, dword ptr [rcx + 4]
	mov	rdi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rsi, 32
	or	rsi, rbx
	jmp	.LBB43_42
.LBB43_55:
	mov	rax, qword ptr [rbp + 80]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB43_57
.Ltmp172:
	mov	rcx, qword ptr [rbp + 72]
	call	rax
.Ltmp173:
.LBB43_57:
	mov	rax, qword ptr [rbp + 80]
	mov	rdx, qword ptr [rax + 8]
	mov	ebx, 5
	test	rdx, rdx
	je	.LBB43_58
	mov	rax, qword ptr [rbp + 80]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 72]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB43_58:
	xor	esi, esi
	or	rsi, rbx
	jmp	.LBB43_42
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?dtor$37@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$37@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?dtor$37@?0?__rjc_treeMap_checked_scalar@4HA"
.LBB43_37:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	lea	rcx, [rbp + 40]
	call	_ZN99_$LT$alloc..collections..btree..map..BTreeMap$LT$K$C$V$C$A$GT$$u20$as$u20$core..ops..drop..Drop$GT$4drop17h24e88e72624c47bfE
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?catch$44@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$44@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?catch$44@?0?__rjc_treeMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB43_44:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?catch$45@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$45@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?catch$45@?0?__rjc_treeMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB43_45:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 96]
.Ltmp168:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 72], rax
	mov	qword ptr [rbp + 80], rdx
.Ltmp169:
	lea	rax, [rip + .LBB43_51]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?catch$47@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$47@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?catch$47@?0?__rjc_treeMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB43_47:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?catch$48@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$48@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?catch$48@?0?__rjc_treeMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB43_48:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
.Ltmp166:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 72], rax
	mov	qword ptr [rbp + 80], rdx
.Ltmp167:
	lea	rax, [rip + .LBB43_51]
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?dtor$50@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$50@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?dtor$50@?0?__rjc_treeMap_checked_scalar@4HA"
.LBB43_50:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 72]
	mov	rdx, qword ptr [rbp + 80]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?dtor$60@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$60@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?dtor$60@?0?__rjc_treeMap_checked_scalar@4HA"
.LBB43_60:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp + 80]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB43_62
	mov	rax, qword ptr [rbp + 80]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 72]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB43_62:
	nop
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?catch$63@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$63@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?catch$63@?0?__rjc_treeMap_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB43_63:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_treeMap_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.def	"?dtor$72@?0?__rjc_treeMap_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$72@?0?__rjc_treeMap_checked_scalar@4HA":
.seh_proc "?dtor$72@?0?__rjc_treeMap_checked_scalar@4HA"
.LBB43_72:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 40
	.seh_stackalloc 40
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	qword ptr [rbp + 40], 0
	mov	qword ptr [rbp + 56], 0
	.seh_startepilogue
	add	rsp, 40
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
.Lfunc_end18:
	.section	.rdata,"dr",associative,__rjc_treeMap_checked_scalar,unique,50
	.p2align	2, 0x0
.LJTI43_0:
	.long	.LBB43_65-.LJTI43_0
	.long	.LBB43_66-.LJTI43_0
	.long	.LBB43_67-.LJTI43_0
	.long	.LBB43_68-.LJTI43_0
	.long	.LBB43_69-.LJTI43_0
	.long	.LBB43_70-.LJTI43_0
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_treeMap_checked_scalar,unique,18
	.p2align	2, 0x0
$cppxdata$__rjc_treeMap_checked_scalar:
	.long	429065506
	.long	12
	.long	$stateUnwindMap$__rjc_treeMap_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_treeMap_checked_scalar@IMGREL
	.long	17
	.long	$ip2state$__rjc_treeMap_checked_scalar@IMGREL
	.long	216
	.long	0
	.long	1
$stateUnwindMap$__rjc_treeMap_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$60@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$50@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$37@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	4
	.long	"?dtor$72@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	6
	.long	0
	.long	6
	.long	0
	.long	6
	.long	0
	.long	6
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_treeMap_checked_scalar:
	.long	3
	.long	5
	.long	10
	.long	2
	.long	$handlerMap$0$__rjc_treeMap_checked_scalar@IMGREL
	.long	7
	.long	7
	.long	8
	.long	1
	.long	$handlerMap$1$__rjc_treeMap_checked_scalar@IMGREL
	.long	9
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$2$__rjc_treeMap_checked_scalar@IMGREL
	.long	0
	.long	10
	.long	11
	.long	1
	.long	$handlerMap$3$__rjc_treeMap_checked_scalar@IMGREL
$handlerMap$0$__rjc_treeMap_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	224
	.long	"?catch$45@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	120
	.long	64
	.long	0
	.long	0
	.long	"?catch$48@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$1$__rjc_treeMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$44@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$2$__rjc_treeMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$47@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	120
$handlerMap$3$__rjc_treeMap_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$63@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	120
$ip2state$__rjc_treeMap_checked_scalar:
	.long	.Lfunc_begin18@IMGREL
	.long	-1
	.long	.Ltmp160@IMGREL+1
	.long	5
	.long	.Ltmp164@IMGREL+1
	.long	4
	.long	.Ltmp162@IMGREL+1
	.long	3
	.long	.Ltmp158@IMGREL+1
	.long	0
	.long	.Ltmp170@IMGREL+1
	.long	2
	.long	.Ltmp172@IMGREL+1
	.long	1
	.long	.Ltmp173@IMGREL+1
	.long	-1
	.long	"?catch$44@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	8
	.long	"?catch$45@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	6
	.long	.Ltmp168@IMGREL+1
	.long	7
	.long	.Ltmp169@IMGREL+1
	.long	6
	.long	"?catch$47@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	10
	.long	"?catch$48@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	6
	.long	.Ltmp166@IMGREL+1
	.long	9
	.long	.Ltmp167@IMGREL+1
	.long	6
	.long	"?catch$63@?0?__rjc_treeMap_checked_scalar@4HA"@IMGREL
	.long	11
	.section	.text,"xr",one_only,__rjc_treeMap_checked_scalar,unique,49

	.def	__rjc_vec_checked_scalar;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.globl	__rjc_vec_checked_scalar
	.p2align	4
__rjc_vec_checked_scalar:
.Lfunc_begin19:
.seh_proc __rjc_vec_checked_scalar
	.seh_handler __CxxFrameHandler3, @unwind, @except
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 168
	.seh_stackalloc 168
	lea	rbp, [rsp + 128]
	.seh_setframe rbp, 128
	.seh_endprologue
	mov	qword ptr [rbp + 24], -2
	mov	qword ptr [rbp], rcx
	mov	qword ptr [rbp - 32], rdx
	mov	eax, dword ptr [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	test	eax, eax
	jne	.LBB44_30
.LBB44_1:
	mov	r15, qword ptr [rbp - 32]
	mov	qword ptr [rbp - 24], 0
	mov	qword ptr [rbp - 16], 4
	mov	qword ptr [rbp - 8], 0
	xor	esi, esi
	mov	r12d, 1
	lea	rdi, [rbp - 64]
	lea	rbx, [rbp - 24]
	xor	r13d, r13d
	jmp	.LBB44_3
	.p2align	4
.LBB44_2:
	imul	r12d, r12d, 1103515245
	add	r12d, 12345
	mov	eax, r12d
	shr	eax, 8
	mov	rcx, qword ptr [rbp - 16]
	mov	dword ptr [rcx + 4*rsi], eax
	inc	rsi
	mov	qword ptr [rbp - 8], rsi
	inc	r13d
.LBB44_3:
	cmp	r13d, r15d
	jge	.LBB44_9
	mov	r14, qword ptr [rbp - 24]
	cmp	r14, rsi
	je	.LBB44_7
	cmp	rsi, r14
	jne	.LBB44_2
.LBB44_6:
.Ltmp178:
	mov	rcx, rbx
	call	_ZN5alloc7raw_vec19RawVec$LT$T$C$A$GT$8grow_one17h7f6508ba8fc2e31eE
.Ltmp179:
	jmp	.LBB44_2
.LBB44_7:
	lea	r14, [rsi + rsi]
	cmp	r14, 5
	mov	eax, 4
	cmovb	r14, rax
	mov	r8, qword ptr [rbp - 16]
	mov	qword ptr [rsp + 40], 4
	mov	qword ptr [rsp + 32], 4
	mov	rcx, rdi
	mov	rdx, rsi
	mov	r9, r14
	call	_ZN5alloc7raw_vec20RawVecInner$LT$A$GT$11finish_grow17h57c0a541a52c97c5E.llvm.14451530383009638114
	cmp	dword ptr [rbp - 64], 1
	je	.LBB44_29
	mov	rax, qword ptr [rbp - 56]
	mov	qword ptr [rbp - 16], rax
	mov	qword ptr [rbp - 24], r14
	mov	rsi, qword ptr [rbp - 8]
	cmp	rsi, r14
	jne	.LBB44_2
	jmp	.LBB44_6
.LBB44_9:
	mov	edi, 6
	test	r15d, r15d
	jle	.LBB44_13
	lea	eax, [r15 - 1]
	cmp	rsi, rax
	jbe	.LBB44_31
	mov	rax, qword ptr [rbp - 16]
	mov	ecx, r15d
	and	ecx, 2147483647
	cmp	ecx, 3
	ja	.LBB44_14
	xor	edx, edx
	xor	esi, esi
	jmp	.LBB44_23
.LBB44_13:
	xor	esi, esi
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	jne	.LBB44_25
	jmp	.LBB44_26
.LBB44_14:
	cmp	ecx, 16
	jae	.LBB44_16
	xor	edx, edx
	xor	esi, esi
	jmp	.LBB44_20
.LBB44_16:
	mov	edx, r15d
	and	edx, 2147483632
	vpxor	xmm0, xmm0, xmm0
	xor	r8d, r8d
	vpxor	xmm1, xmm1, xmm1
	vpxor	xmm2, xmm2, xmm2
	vpxor	xmm3, xmm3, xmm3
	.p2align	4
.LBB44_17:
	vpmovsxdq	ymm4, xmmword ptr [rax + 4*r8]
	vpaddq	ymm0, ymm0, ymm4
	vpmovsxdq	ymm4, xmmword ptr [rax + 4*r8 + 16]
	vpaddq	ymm1, ymm1, ymm4
	vpmovsxdq	ymm4, xmmword ptr [rax + 4*r8 + 32]
	vpmovsxdq	ymm5, xmmword ptr [rax + 4*r8 + 48]
	vpaddq	ymm2, ymm2, ymm4
	vpaddq	ymm3, ymm3, ymm5
	add	r8, 16
	cmp	rdx, r8
	jne	.LBB44_17
	vpaddq	ymm0, ymm1, ymm0
	vpaddq	ymm0, ymm2, ymm0
	vpaddq	ymm0, ymm3, ymm0
	vextracti128	xmm1, ymm0, 1
	vpaddq	xmm0, xmm0, xmm1
	vpshufd	xmm1, xmm0, 238
	vpaddq	xmm0, xmm0, xmm1
	vmovq	rsi, xmm0
	cmp	ecx, edx
	je	.LBB44_24
	test	r15b, 12
	je	.LBB44_23
.LBB44_20:
	mov	r8, rdx
	mov	edx, r15d
	and	edx, 2147483644
	vmovq	xmm0, rsi
	.p2align	4
.LBB44_21:
	vpmovsxdq	ymm1, xmmword ptr [rax + 4*r8]
	vpaddq	ymm0, ymm0, ymm1
	add	r8, 4
	cmp	rdx, r8
	jne	.LBB44_21
	vextracti128	xmm1, ymm0, 1
	vpaddq	xmm0, xmm0, xmm1
	vpshufd	xmm1, xmm0, 238
	vpaddq	xmm0, xmm0, xmm1
	vmovq	rsi, xmm0
	cmp	ecx, edx
	je	.LBB44_24
	.p2align	4
.LBB44_23:
	movsxd	r8, dword ptr [rax + 4*rdx]
	add	rsi, r8
	inc	rdx
	cmp	rcx, rdx
	jne	.LBB44_23
.LBB44_24:
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	je	.LBB44_26
.LBB44_25:
	mov	rcx, qword ptr [rbp - 16]
	shl	rdx, 2
	mov	r8d, 4
	vzeroupper
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB44_26:
	movabs	rax, -4294967296
	lea	rcx, [rbp - 32]
	and	rcx, rax
	or	rdi, rcx
	cmp	edi, 6
	jne	.LBB44_50
.LBB44_27:
	xor	edx, edx
.LBB44_28:
	mov	rax, qword ptr [rbp]
	mov	qword ptr [rax], rsi
	mov	qword ptr [rax + 8], rdx
	.seh_startepilogue
	add	rsp, 168
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	vzeroupper
	ret
.LBB44_29:
	mov	rax, qword ptr [rbp - 8]
	lea	rsi, [4*rax + 4]
	mov	rax, rsi
	shr	rax, 63
	lea	rdi, [2*rax + 3]
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	jne	.LBB44_25
	jmp	.LBB44_26
.LBB44_30:
	mov	byte ptr [rbp - 24], 1
	lea	rax, [rbp - 24]
	mov	qword ptr [rbp - 64], rax
.Ltmp174:
	lea	rax, [rip + anon.f70445cad79adf6c0f912f891859e773.15]
	mov	qword ptr [rsp + 32], rax
	lea	rcx, [rip + _ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E]
	lea	r9, [rip + anon.f70445cad79adf6c0f912f891859e773.56]
	lea	r8, [rbp - 64]
	xor	edx, edx
	call	_ZN3std3sys4sync4once5futex4Once4call17h6d2b485ac1d1adb7E
.Ltmp175:
	jmp	.LBB44_1
.LBB44_31:
.Ltmp176:
	lea	r8, [rip + anon.f70445cad79adf6c0f912f891859e773.52]
	mov	rcx, rsi
	mov	rdx, rsi
	call	_ZN4core9panicking18panic_bounds_check17h0820c76ee752d65cE
.Ltmp177:
	ud2
.LBB44_41:
$ehgcr_44_41:
.Ltmp184:
	lea	rcx, [rbp - 64]
	mov	rdx, qword ptr [rbp + 8]
	mov	rax, qword ptr [rbp + 16]
	call	qword ptr [rax + 24]
.Ltmp185:
	vmovdqa	xmm0, xmmword ptr [rbp - 64]
	vpxor	xmm0, xmm0, xmmword ptr [rip + __xmm@955079e13e66965376217b599e5993bd]
	vptest	xmm0, xmm0
	jne	.LBB44_44
	mov	rcx, qword ptr [rbp + 8]
	mov	ebx, dword ptr [rcx]
	mov	edi, dword ptr [rcx + 4]
	mov	rsi, qword ptr [rcx + 8]
	mov	edx, 16
	mov	r8d, 8
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
	shl	rdi, 32
	jmp	.LBB44_49
.LBB44_44:
	mov	rax, qword ptr [rbp + 16]
	mov	rax, qword ptr [rax]
	test	rax, rax
	je	.LBB44_46
.Ltmp186:
	mov	rcx, qword ptr [rbp + 8]
	call	rax
.Ltmp187:
.LBB44_46:
	mov	rax, qword ptr [rbp + 16]
	mov	rdx, qword ptr [rax + 8]
	mov	ebx, 5
	test	rdx, rdx
	je	.LBB44_48
	mov	rax, qword ptr [rbp + 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB44_48:
	xor	edi, edi
.LBB44_49:
	or	rdi, rbx
	cmp	edi, 6
	je	.LBB44_27
.LBB44_50:
	mov	qword ptr [rbp - 80], rdi
	mov	qword ptr [rbp - 72], rsi
	mov	ecx, edi
	lea	rax, [rip + .LJTI44_0]
	movsxd	rdx, dword ptr [rax + 4*rcx]
	add	rdx, rax
	jmp	rdx
.LBB44_51:
	mov	edx, 1
	mov	rsi, rcx
	jmp	.LBB44_28
.LBB44_52:
	mov	edx, 6
	jmp	.LBB44_28
.LBB44_53:
	sar	rdi, 32
	mov	edx, 3
	mov	rsi, rdi
	jmp	.LBB44_28
.LBB44_54:
	mov	edx, 4
	jmp	.LBB44_28
.LBB44_55:
	mov	edx, 2
	mov	rsi, qword ptr [rbp - 76]
	jmp	.LBB44_28
.LBB44_56:
	mov	edx, 5
	xor	esi, esi
	jmp	.LBB44_28
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?dtor$33@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$33@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?dtor$33@?0?__rjc_vec_checked_scalar@4HA"
.LBB44_33:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rdx, qword ptr [rbp - 24]
	test	rdx, rdx
	je	.LBB44_35
	mov	rcx, qword ptr [rbp - 16]
	shl	rdx, 2
	mov	r8d, 4
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB44_35:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?catch$36@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$36@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?catch$36@?0?__rjc_vec_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB44_36:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 32]
.Ltmp182:
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 8], rax
	mov	qword ptr [rbp + 16], rdx
.Ltmp183:
	lea	rax, [rip + .LBB44_41]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?catch$38@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$38@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?catch$38@?0?__rjc_vec_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB44_38:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?catch$39@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$39@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?catch$39@?0?__rjc_vec_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB44_39:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
.Ltmp180:
	xor	ecx, ecx
	call	_ZN3std9panicking12catch_unwind7cleanup17h6114f6c373ae9236E
	mov	qword ptr [rbp + 8], rax
	mov	qword ptr [rbp + 16], rdx
.Ltmp181:
	lea	rax, [rip + .LBB44_41]
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?dtor$57@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$57@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?dtor$57@?0?__rjc_vec_checked_scalar@4HA"
.LBB44_57:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rax, qword ptr [rbp + 16]
	mov	rdx, qword ptr [rax + 8]
	test	rdx, rdx
	je	.LBB44_59
	mov	rax, qword ptr [rbp + 16]
	mov	r8, qword ptr [rax + 16]
	mov	rcx, qword ptr [rbp + 8]
	call	_RNvCs1Y7DaGC1cwg_7___rustc14___rust_dealloc
.LBB44_59:
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?catch$60@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$60@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?catch$60@?0?__rjc_vec_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB44_60:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?dtor$61@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?dtor$61@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?dtor$61@?0?__rjc_vec_checked_scalar@4HA"
.LBB44_61:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	mov	rcx, qword ptr [rbp + 8]
	mov	rdx, qword ptr [rbp + 16]
	call	_ZN4core3ptr91drop_in_place$LT$alloc..boxed..Box$LT$dyn$u20$core..any..Any$u2b$core..marker..Send$GT$$GT$17hd9538bf644d61566E
	nop
	.seh_startepilogue
	add	rsp, 56
	pop	rbx
	pop	rdi
	pop	rsi
	pop	r12
	pop	r13
	pop	r14
	pop	r15
	pop	rbp
	.seh_endepilogue
	ret
	.seh_handlerdata
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.def	"?catch$62@?0?__rjc_vec_checked_scalar@4HA";
	.scl	3;
	.type	32;
	.endef
	.p2align	4
"?catch$62@?0?__rjc_vec_checked_scalar@4HA":
.seh_proc "?catch$62@?0?__rjc_vec_checked_scalar@4HA"
	.seh_handler __CxxFrameHandler3, @unwind, @except
.LBB44_62:
	mov	qword ptr [rsp + 16], rdx
	push	rbp
	.seh_pushreg rbp
	push	r15
	.seh_pushreg r15
	push	r14
	.seh_pushreg r14
	push	r13
	.seh_pushreg r13
	push	r12
	.seh_pushreg r12
	push	rsi
	.seh_pushreg rsi
	push	rdi
	.seh_pushreg rdi
	push	rbx
	.seh_pushreg rbx
	sub	rsp, 56
	.seh_stackalloc 56
	lea	rbp, [rdx + 128]
	.seh_endprologue
	call	_ZN4core9panicking19panic_cannot_unwind17h8096a73a325ef2caE
	int3
.Lfunc_end19:
	.section	.rdata,"dr",associative,__rjc_vec_checked_scalar,unique,52
	.p2align	2, 0x0
.LJTI44_0:
	.long	.LBB44_51-.LJTI44_0
	.long	.LBB44_55-.LJTI44_0
	.long	.LBB44_53-.LJTI44_0
	.long	.LBB44_54-.LJTI44_0
	.long	.LBB44_52-.LJTI44_0
	.long	.LBB44_56-.LJTI44_0
	.seh_handlerdata
	.long	$cppxdata$__rjc_vec_checked_scalar@IMGREL
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51
	.seh_endproc
	.section	.xdata,"dr",associative,__rjc_vec_checked_scalar,unique,19
	.p2align	2, 0x0
$cppxdata$__rjc_vec_checked_scalar:
	.long	429065506
	.long	11
	.long	$stateUnwindMap$__rjc_vec_checked_scalar@IMGREL
	.long	4
	.long	$tryMap$__rjc_vec_checked_scalar@IMGREL
	.long	16
	.long	$ip2state$__rjc_vec_checked_scalar@IMGREL
	.long	152
	.long	0
	.long	1
$stateUnwindMap$__rjc_vec_checked_scalar:
	.long	-1
	.long	0
	.long	0
	.long	"?dtor$57@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	0
	.long	"?dtor$61@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	3
	.long	"?dtor$33@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	0
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	5
	.long	0
	.long	-1
	.long	0
$tryMap$__rjc_vec_checked_scalar:
	.long	3
	.long	4
	.long	9
	.long	2
	.long	$handlerMap$0$__rjc_vec_checked_scalar@IMGREL
	.long	6
	.long	6
	.long	7
	.long	1
	.long	$handlerMap$1$__rjc_vec_checked_scalar@IMGREL
	.long	8
	.long	8
	.long	9
	.long	1
	.long	$handlerMap$2$__rjc_vec_checked_scalar@IMGREL
	.long	0
	.long	9
	.long	10
	.long	1
	.long	$handlerMap$3$__rjc_vec_checked_scalar@IMGREL
$handlerMap$0$__rjc_vec_checked_scalar:
	.long	8
	.long	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info@IMGREL
	.long	160
	.long	"?catch$36@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	136
	.long	64
	.long	0
	.long	0
	.long	"?catch$39@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$1$__rjc_vec_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$38@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$2$__rjc_vec_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$60@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	136
$handlerMap$3$__rjc_vec_checked_scalar:
	.long	64
	.long	0
	.long	0
	.long	"?catch$62@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	136
$ip2state$__rjc_vec_checked_scalar:
	.long	.Lfunc_begin19@IMGREL
	.long	-1
	.long	.Ltmp178@IMGREL+1
	.long	4
	.long	.Ltmp174@IMGREL+1
	.long	0
	.long	.Ltmp176@IMGREL+1
	.long	4
	.long	.Ltmp184@IMGREL+1
	.long	2
	.long	.Ltmp186@IMGREL+1
	.long	1
	.long	.Ltmp187@IMGREL+1
	.long	-1
	.long	"?catch$36@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp182@IMGREL+1
	.long	6
	.long	.Ltmp183@IMGREL+1
	.long	5
	.long	"?catch$38@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	7
	.long	"?catch$39@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	5
	.long	.Ltmp180@IMGREL+1
	.long	8
	.long	.Ltmp181@IMGREL+1
	.long	5
	.long	"?catch$60@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	9
	.long	"?catch$62@?0?__rjc_vec_checked_scalar@4HA"@IMGREL
	.long	10
	.section	.text,"xr",one_only,__rjc_vec_checked_scalar,unique,51

	.def	rjc_abi_version;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,rjc_abi_version,unique,53
	.globl	rjc_abi_version
	.p2align	4
rjc_abi_version:
	mov	eax, 2
	ret

	.def	rjc_cpu_level;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,rjc_cpu_level,unique,54
	.globl	rjc_cpu_level
	.p2align	4
rjc_cpu_level:
	mov	eax, 3
	ret

	.def	main;
	.scl	2;
	.type	32;
	.endef
	.section	.text,"xr",one_only,main,unique,55
	.globl	main
	.p2align	4
main:
.seh_proc main
	sub	rsp, 56
	.seh_stackalloc 56
	.seh_endprologue
	mov	r9, rdx
	movsxd	r8, ecx
	lea	rax, [rip + _ZN1m4main17h75aee98a3666cac9E]
	mov	qword ptr [rsp + 48], rax
	mov	byte ptr [rsp + 32], 0
	lea	rdx, [rip + anon.f5326e38f10a3aa567085e816a72ce85.0.llvm.57446362963806820]
	lea	rcx, [rsp + 48]
	call	_ZN3std2rt19lang_start_internal17ha56e367f773e1a57E
	nop
	.seh_startepilogue
	add	rsp, 56
	.seh_endepilogue
	ret
	.seh_endproc

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.0,unique,56
anon.f70445cad79adf6c0f912f891859e773.0:
	.asciz	"n_abi"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.1,unique,57
anon.f70445cad79adf6c0f912f891859e773.1:
	.asciz	"()J"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.2,unique,58
anon.f70445cad79adf6c0f912f891859e773.2:
	.asciz	"n_cpu"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.3,unique,59
anon.f70445cad79adf6c0f912f891859e773.3:
	.asciz	"n_vec"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.4,unique,60
anon.f70445cad79adf6c0f912f891859e773.4:
	.asciz	"(J)J"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.5,unique,61
anon.f70445cad79adf6c0f912f891859e773.5:
	.asciz	"n_deque"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.6,unique,62
anon.f70445cad79adf6c0f912f891859e773.6:
	.asciz	"n_linked"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.7,unique,63
anon.f70445cad79adf6c0f912f891859e773.7:
	.asciz	"n_heap"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.8,unique,64
anon.f70445cad79adf6c0f912f891859e773.8:
	.asciz	"n_hashMap"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.9,unique,65
anon.f70445cad79adf6c0f912f891859e773.9:
	.asciz	"n_fastMap"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.10,unique,66
anon.f70445cad79adf6c0f912f891859e773.10:
	.asciz	"n_treeMap"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.11,unique,67
anon.f70445cad79adf6c0f912f891859e773.11:
	.asciz	"n_built"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.12,unique,68
anon.f70445cad79adf6c0f912f891859e773.12:
	.asciz	"n_style"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.13,unique,69
anon.f70445cad79adf6c0f912f891859e773.13:
	.asciz	"C:\\Users\\Lize\\Documents\\Coding\\RJC\\build\\deq\\m-none-off-16.rs"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.14,unique,70
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.14:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000\357\001\000\000\031\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.15,unique,71
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.15:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000L\000\000\000\013\000\000"

	.section	.data,"dw",discard,_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info,unique,72
	.globl	_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info
	.p2align	4, 0x0
_RNvCs1Y7DaGC1cwg_7___rustc22___rust_panic_type_info:
	.quad	"??_7type_info@@6B@"
	.quad	0
	.asciz	"rust_panic"
	.zero	5

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.16,unique,73
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.16:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.17,unique,74
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.17:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.18,unique,75
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.18:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.19,unique,76
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.19:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.20,unique,77
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.20:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.21,unique,78
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.21:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.22,unique,79
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.22:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.23,unique,80
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.23:
	.asciz	"\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\000\001\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h282c5b5d9b516dbfE
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E
	.quad	_ZN1m11__rjc_guard28_$u7b$$u7b$closure$u7d$$u7d$28_$u7b$$u7b$closure$u7d$$u7d$17h19772e916cac0f06E

	.section	.data,"dw",one_only,_ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E,unique,81
	.p2align	2, 0x0
_ZN1m11__rjc_guard5QUIET17hbd2599e95d94b882E:
	.asciz	"\003\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.25,unique,82
	.p2align	4, 0x0
anon.f70445cad79adf6c0f912f891859e773.25:
	.zero	16,255

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.26,unique,83
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.26:
	.quad	anon.f70445cad79adf6c0f912f891859e773.25
	.zero	24

	.section	.bss,"bw",one_only,_ZN1m13RJC_JNI_STYLE17hbdfa982fe0fab885E.0,unique,84
	.p2align	3, 0x0
_ZN1m13RJC_JNI_STYLE17hbdfa982fe0fab885E.0:
	.quad	0

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.27,unique,85
anon.f70445cad79adf6c0f912f891859e773.27:
	.ascii	"/ by zero"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.28,unique,86
anon.f70445cad79adf6c0f912f891859e773.28:
	.ascii	"java/lang/ArithmeticException"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.29,unique,87
anon.f70445cad79adf6c0f912f891859e773.29:
	.asciz	"\006Index \300\032 out of bounds for length \300"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.30,unique,88
anon.f70445cad79adf6c0f912f891859e773.30:
	.ascii	"java/lang/ArrayIndexOutOfBoundsException"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.31,unique,89
anon.f70445cad79adf6c0f912f891859e773.31:
	.ascii	"java/lang/NegativeArraySizeException"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.32,unique,90
anon.f70445cad79adf6c0f912f891859e773.32:
	.asciz	"!RJC native allocation failed for \300\006 bytes"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.33,unique,91
anon.f70445cad79adf6c0f912f891859e773.33:
	.ascii	"RJC native allocation failed"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.34,unique,92
anon.f70445cad79adf6c0f912f891859e773.34:
	.ascii	"java/lang/OutOfMemoryError"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.35,unique,93
anon.f70445cad79adf6c0f912f891859e773.35:
	.ascii	"integer overflow"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.36,unique,94
anon.f70445cad79adf6c0f912f891859e773.36:
	.ascii	"long overflow"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.37,unique,95
anon.f70445cad79adf6c0f912f891859e773.37:
	.ascii	"Overflow to represent absolute value of Integer.MIN_VALUE"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.38,unique,96
anon.f70445cad79adf6c0f912f891859e773.38:
	.ascii	"Overflow to represent absolute value of Long.MIN_VALUE"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.39,unique,97
anon.f70445cad79adf6c0f912f891859e773.39:
	.ascii	"a Rust library function panicked in native code"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.40,unique,98
anon.f70445cad79adf6c0f912f891859e773.40:
	.ascii	"dev/rjc/rust/Panic"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.41,unique,99
anon.f70445cad79adf6c0f912f891859e773.41:
	.asciz	"!unknown RJC native result status \300"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.42,unique,100
anon.f70445cad79adf6c0f912f891859e773.42:
	.ascii	"java/lang/IllegalStateException"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.43,unique,101
anon.f70445cad79adf6c0f912f891859e773.43:
	.ascii	"explicit panic"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.44,unique,102
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.44:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000I\003\000\000m\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.46,unique,103
anon.f70445cad79adf6c0f912f891859e773.46:
	.ascii	"hand"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.47,unique,104
anon.f70445cad79adf6c0f912f891859e773.47:
	.ascii	"gen"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.48,unique,105
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.48:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000K\003\000\000\020\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.49,unique,106
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.49:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000K\003\000\000!\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.50,unique,107
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.50:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000K\003\000\000~\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.51,unique,108
anon.f70445cad79adf6c0f912f891859e773.51:
	.asciz	"\300\001 \305 \000\000p\002\000\b (first \305 \000\000p\002\000\006 last \305 \000\000p\002\000\002) "

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.52,unique,109
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.52:
	.quad	anon.f70445cad79adf6c0f912f891859e773.13
	.asciz	"=\000\000\000\000\000\000\000O\002\000\000\032\000\000"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.53,unique,110
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.53:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h70edd32e577e56d0E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hccd7654265bec850E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.54,unique,111
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.54:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hf4b84d9bfd0a06d0E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17he3a99501aa8e5c3bE

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.55,unique,112
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.55:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hbe3b14bc94b9e617E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h3f0258fd44070432E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.56,unique,113
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.56:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17hcb387a64b32abae3E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17ha3b5b219f3b98170E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.57,unique,114
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.57:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h02b251df8a36fd56E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h7edb752986f9e78bE

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.58,unique,115
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.58:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h519a6d4ff908b6d7E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h24fddaca22c64c74E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.59,unique,116
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.59:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h27bc7e95c21ee8b0E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17hcab6ac6b29174ab7E

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.60,unique,117
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.60:
	.asciz	"\000\000\000\000\000\000\000\000\b\000\000\000\000\000\000\000\b\000\000\000\000\000\000"
	.quad	_ZN4core3ops8function6FnOnce40call_once$u7b$$u7b$vtable.shim$u7d$$u7d$17h51b47dceddc2ab06E
	.quad	_ZN3std4sync4once4Once9call_once28_$u7b$$u7b$closure$u7d$$u7d$17h06bb4a595f5b83beE

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.61,unique,118
anon.f70445cad79adf6c0f912f891859e773.61:
	.asciz	"C:\\Users\\Lize\\.rustup\\toolchains\\stable-x86_64-pc-windows-msvc\\lib/rustlib/src/rust\\library\\std\\src\\sync\\once.rs"

	.section	.rdata,"dr",one_only,anon.f70445cad79adf6c0f912f891859e773.62,unique,119
	.p2align	3, 0x0
anon.f70445cad79adf6c0f912f891859e773.62:
	.quad	anon.f70445cad79adf6c0f912f891859e773.61
	.asciz	"p\000\000\000\000\000\000\000\237\000\000\0002\000\000"

	.section	.rdata,"dr",one_only,switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE,unique,120
	.p2align	3, 0x0
switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE:
	.quad	16
	.quad	13
	.quad	57

	.section	.rdata,"dr",one_only,switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel,unique,121
	.p2align	2, 0x0
switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel:
	.long	anon.f70445cad79adf6c0f912f891859e773.35-switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel
	.long	anon.f70445cad79adf6c0f912f891859e773.36-switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel
	.long	anon.f70445cad79adf6c0f912f891859e773.37-switch.table._ZN1m16__rjc_jni_result17h816252105859ebbdE.67.rel

	.globl	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1cpu
	.def	Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1cpu;
	.scl	2;
	.type	32;
	.endef
Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1cpu = Java_demo_bench__1_1RjcNative_1CollectionKernels_n_1built
	.globl	_fltused
